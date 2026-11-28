package com.promptguard.gateway;

import com.promptguard.dto.ProviderStatus;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.provider.AiProvider;
import com.promptguard.gateway.provider.AiProviderException;
import com.promptguard.gateway.provider.AiResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Sends a request to the FIRST healthy provider in the routing order, with automatic failover.
 *
 * <pre>
 *   AI_ROUTING=openai,mock
 *
 *   openai ──OK──► answer (provider = "openai")
 *     │ fails (down, timeout, 5xx, 429)
 *     ▼
 *   mock ───OK──► answer (provider = "mock")
 *     │ fails
 *     ▼
 *   AiProviderException "All AI providers failed" → 502
 * </pre>
 *
 * <h2>Circuit breaker (one per provider)</h2>
 * Like the fuse box in a house: if a provider keeps failing, stop calling it for a while instead
 * of making every user wait for a 60-second timeout.
 * <pre>
 *   CLOSED ──(≥50% of the last 10 calls failed)──► OPEN ──(30 s)──► HALF_OPEN
 *     ▲                                             │ calls skipped     │ 2 test calls
 *     └──────────────── test calls succeed ◄────────┴── fail → OPEN ◄───┘
 * </pre>
 * While OPEN, {@code CallNotPermittedException} is thrown instantly and we move to the next
 * provider: failover takes milliseconds instead of a timeout.
 */
@Service
public class AiRouter {

    private static final Logger log = LoggerFactory.getLogger(AiRouter.class);

    /** One provider in the chain together with its circuit breaker. */
    private record Route(AiProvider provider, CircuitBreaker breaker) {
    }

    private final List<Route> chain;

    public AiRouter(List<AiProvider> providers, AiProperties properties) {
        // Collectors.toMap: build a Map name → provider from the list of all provider beans.
        Map<String, AiProvider> byName = providers.stream()
                .collect(Collectors.toMap(AiProvider::name, Function.identity()));

        AiProperties.CircuitBreaker cb = properties.circuitBreaker();
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .failureRateThreshold(cb.failureRatePercent())
                .slidingWindowSize(cb.windowSize())
                .minimumNumberOfCalls(cb.minimumCalls())
                .waitDurationInOpenState(Duration.ofSeconds(cb.openSeconds()))
                .permittedNumberOfCallsInHalfOpenState(2)
                // A "bad request" (non-retryable) is the CLIENT's fault, not the provider's,
                // so it must not count towards opening the circuit. Everything else does.
                .recordException(e -> !(e instanceof AiProviderException ape) || ape.isRetryable())
                .build();
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(config);

        List<Route> routes = new ArrayList<>();
        for (String name : properties.routing()) {
            AiProvider provider = byName.get(name.trim());
            // Fail fast at STARTUP with a clear message, not on the first user request.
            if (provider == null) {
                throw new IllegalStateException("AI_ROUTING names unknown provider '" + name
                        + "'. Known: " + byName.keySet());
            }
            if (!provider.isConfigured()) {
                throw new IllegalStateException("AI_ROUTING includes '" + name
                        + "' but it is not configured (for openai: set OPENAI_API_KEY)");
            }
            routes.add(new Route(provider, registry.circuitBreaker(provider.name())));
        }
        this.chain = List.copyOf(routes);
        log.info("AI routing order: {}", chain.stream().map(r -> r.provider().name()).toList());
    }

    /** The answer plus which provider produced it (for the audit log and a response header). */
    public record RoutedResponse(AiResponse response, String provider) {
    }

    public RoutedResponse complete(ChatCompletionRequest request) {
        List<String> failures = new ArrayList<>();
        for (Route route : chain) {
            String name = route.provider().name();
            try {
                // executeSupplier: run the call THROUGH the breaker, which records success/failure
                // and throws CallNotPermittedException immediately while the circuit is OPEN.
                AiResponse response = route.breaker().executeSupplier(() -> route.provider().complete(request));
                if (!failures.isEmpty()) {
                    log.warn("Failover: answered by '{}' after: {}", name, failures);
                }
                return new RoutedResponse(response, name);
            } catch (CallNotPermittedException e) {
                failures.add(name + ": circuit open");
            } catch (AiProviderException e) {
                if (!e.isRetryable()) {
                    throw e;   // the request itself is bad: other providers would refuse it too
                }
                failures.add(name + ": " + e.getMessage());
            } catch (RuntimeException e) {
                failures.add(name + ": unexpected error");   // never log/keep unknown messages
            }
        }
        throw new AiProviderException("All AI providers failed (" + String.join("; ", failures) + ")");
    }

    /** Circuit state of every provider, for the admin status endpoint. */
    public List<ProviderStatus> status() {
        return chain.stream().map(route -> {
            CircuitBreaker.Metrics metrics = route.breaker().getMetrics();
            return new ProviderStatus(route.provider().name(), route.breaker().getState().name(),
                    metrics.getFailureRate(), metrics.getNumberOfBufferedCalls(), metrics.getNumberOfFailedCalls());
        }).toList();
    }
}

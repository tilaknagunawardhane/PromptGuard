package com.promptguard.gateway;

import com.promptguard.dto.ProviderStatus;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatMessage;
import com.promptguard.gateway.provider.AiProvider;
import com.promptguard.gateway.provider.AiProviderException;
import com.promptguard.gateway.provider.AiResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Failover and circuit breaker behavior, with small hand-written fake providers
 * (simpler to read here than Mockito stubs).
 */
class AiRouterTest {

    private static final ChatCompletionRequest REQUEST =
            new ChatCompletionRequest("m", List.of(new ChatMessage("user", "hi")), null, null, null);

    /**
     * A fake provider: succeeds, or throws the given exception; counts how often it was called.
     * Not {@code final}: one test subclasses it to override isConfigured().
     */
    private static class FakeProvider implements AiProvider {
        private final String name;
        private final RuntimeException failure;   // null = succeed
        private final AtomicInteger calls = new AtomicInteger();

        FakeProvider(String name, RuntimeException failure) {
            this.name = name;
            this.failure = failure;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public AiResponse complete(ChatCompletionRequest request) {
            calls.incrementAndGet();
            if (failure != null) {
                throw failure;
            }
            return new AiResponse("answer from " + name, "m", 1, 1, "stop");
        }
    }

    private static AiProperties routing(String... names) {
        // window 4, judge after 4 calls, open when ≥50% fail, stay open 60 s
        return new AiProperties(List.of(names), "m", null,
                new AiProperties.CircuitBreaker(50, 4, 4, 60), null, Map.of());
    }

    @Test
    void usesTheFirstProviderWhenHealthy() {
        FakeProvider primary = new FakeProvider("primary", null);
        FakeProvider backup = new FakeProvider("backup", null);
        AiRouter router = new AiRouter(List.of(primary, backup), routing("primary", "backup"));

        AiRouter.RoutedResponse result = router.complete(REQUEST);

        assertThat(result.provider()).isEqualTo("primary");
        assertThat(backup.calls.get()).isZero();
    }

    @Test
    void failsOverToTheNextProvider() {
        FakeProvider primary = new FakeProvider("primary", new AiProviderException("AI provider unreachable"));
        FakeProvider backup = new FakeProvider("backup", null);
        AiRouter router = new AiRouter(List.of(primary, backup), routing("primary", "backup"));

        AiRouter.RoutedResponse result = router.complete(REQUEST);

        assertThat(result.provider()).isEqualTo("backup");
        assertThat(result.response().content()).isEqualTo("answer from backup");
    }

    @Test
    void badRequestIsNotRetriedOnOtherProviders() {
        FakeProvider primary = new FakeProvider("primary",
                new AiProviderException("AI provider returned HTTP 400", null, false));
        FakeProvider backup = new FakeProvider("backup", null);
        AiRouter router = new AiRouter(List.of(primary, backup), routing("primary", "backup"));

        assertThatThrownBy(() -> router.complete(REQUEST)).hasMessage("AI provider returned HTTP 400");
        assertThat(backup.calls.get()).isZero();
    }

    @Test
    void allFailingGivesOneClearError() {
        AiRouter router = new AiRouter(List.of(
                new FakeProvider("a", new AiProviderException("AI provider returned HTTP 503")),
                new FakeProvider("b", new IllegalStateException("secret internals"))), routing("a", "b"));

        assertThatThrownBy(() -> router.complete(REQUEST))
                .isInstanceOf(AiProviderException.class)
                .hasMessageContaining("a: AI provider returned HTTP 503")
                .hasMessageContaining("b: unexpected error")
                .hasMessageNotContaining("secret internals");
    }

    @Test
    void circuitOpensAfterRepeatedFailuresAndStopsCallingTheProvider() {
        FakeProvider flaky = new FakeProvider("flaky", new AiProviderException("timeout"));
        FakeProvider backup = new FakeProvider("backup", null);
        AiRouter router = new AiRouter(List.of(flaky, backup), routing("flaky", "backup"));

        for (int i = 0; i < 4; i++) {            // 4 failures fill the window → circuit opens
            router.complete(REQUEST);
        }
        assertThat(router.status().get(0).circuitState()).isEqualTo("OPEN");

        router.complete(REQUEST);                 // now flaky isn't even called
        router.complete(REQUEST);
        assertThat(flaky.calls.get()).isEqualTo(4);
        assertThat(backup.calls.get()).isEqualTo(6);
    }

    @Test
    void statusListsProvidersInRoutingOrder() {
        AiRouter router = new AiRouter(List.of(new FakeProvider("b", null), new FakeProvider("a", null)),
                routing("a", "b"));

        assertThat(router.status()).extracting(ProviderStatus::name).containsExactly("a", "b");
        assertThat(router.status()).extracting(ProviderStatus::circuitState).containsOnly("CLOSED");
    }

    @Test
    void startupFailsForUnknownOrUnconfiguredProviders() {
        assertThatThrownBy(() -> new AiRouter(List.of(new FakeProvider("mock", null)), routing("openai")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unknown provider 'openai'");

        AiProvider unconfigured = new FakeProvider("openai", null) {
            @Override
            public boolean isConfigured() {
                return false;
            }
        };
        assertThatThrownBy(() -> new AiRouter(List.of(unconfigured), routing("openai")))
                .hasMessageContaining("not configured");
    }
}

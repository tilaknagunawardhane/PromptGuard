package com.promptguard.gateway.provider;

import com.promptguard.gateway.AiProperties;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;

/**
 * Calls a real OpenAI-compatible API.
 *
 * <p>Uses Spring's {@link RestClient}: a fluent HTTP client.
 * {@code post().uri(...).body(...).retrieve().body(X.class)} sends JSON and maps the
 * JSON answer into a Java object with Jackson.
 *
 * <p>Since Phase 5 this bean always exists; {@link #isConfigured()} says whether it has a key.
 * AiRouter refuses to START if AI_ROUTING names "openai" but no key is set (fail fast).
 */
@Component
public class OpenAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiProvider.class);

    /** HTTP statuses that mean "your REQUEST is wrong": another provider won't help. */
    private static final Set<Integer> NOT_RETRYABLE = Set.of(400, 404, 422);

    private final RestClient restClient;
    private final boolean configured;

    public OpenAiProvider(AiProperties properties, RestClient.Builder restClientBuilder) {
        AiProperties.OpenAi config = properties.openai();
        this.configured = config != null && config.apiKey() != null && !config.apiKey().isBlank();

        // Timeouts: never wait forever. Without a read timeout, a hung provider would keep
        // one of our request threads blocked indefinitely, and enough of those take the app down.
        int seconds = config != null && config.timeoutSeconds() > 0 ? config.timeoutSeconds() : 60;
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(seconds));

        // RestClient.Builder is provided by Spring Boot, pre-configured with its ObjectMapper.
        this.restClient = restClientBuilder
                .baseUrl(config != null && config.baseUrl() != null ? config.baseUrl() : "https://api.openai.com/v1")
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + (configured ? config.apiKey() : ""))
                .build();
    }

    @Override
    public String name() {
        return "openai";
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public AiResponse complete(ChatCompletionRequest request) {
        ChatCompletionResponse response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)                              // Java object → JSON
                    .retrieve()                                 // throws on 4xx / 5xx
                    .body(ChatCompletionResponse.class);        // JSON → Java object
        } catch (RestClientResponseException e) {
            // The provider answered with an error status (401 bad key, 429 rate limit, 500...).
            // Log the status only: the error body might echo parts of the prompt.
            int status = e.getStatusCode().value();
            log.warn("OpenAI returned HTTP {}", status);
            throw new AiProviderException("AI provider returned HTTP " + status, e, !NOT_RETRYABLE.contains(status));
        } catch (RestClientException e) {
            // Network problem: DNS, connection refused, timeout...
            log.warn("OpenAI call failed: {}", e.getClass().getSimpleName());
            throw new AiProviderException("AI provider unreachable", e);
        }

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new AiProviderException("AI provider returned an empty response");
        }

        ChatCompletionResponse.Choice first = response.choices().get(0);
        ChatCompletionResponse.Usage usage = response.usage();
        return new AiResponse(
                first.message() == null ? "" : first.message().content(),
                response.model(),
                usage == null ? 0 : usage.promptTokens(),
                usage == null ? 0 : usage.completionTokens(),
                first.finishReason());
    }
}

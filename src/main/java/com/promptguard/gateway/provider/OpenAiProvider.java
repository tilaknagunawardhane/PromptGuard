package com.promptguard.gateway.provider;

import com.promptguard.gateway.AiProperties;
import com.promptguard.gateway.dto.ChatCompletionRequest;
import com.promptguard.gateway.dto.ChatCompletionResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Calls a real OpenAI-compatible API. Active only when {@code AI_PROVIDER=openai}.
 *
 * <p>Uses Spring's {@link RestClient}: a fluent HTTP client.
 * {@code post().uri(...).body(...).retrieve().body(X.class)} sends JSON and maps the
 * JSON answer into a Java object with Jackson.
 *
 * <p>Because our gateway speaks the same format as OpenAI, the masked request can be sent
 * as-is and the response read into the same record type.
 */
@Component
@ConditionalOnProperty(name = "promptguard.ai.provider", havingValue = "openai")
public class OpenAiProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiProvider.class);

    private final RestClient restClient;

    public OpenAiProvider(AiProperties properties, RestClient.Builder restClientBuilder) {
        AiProperties.OpenAi config = properties.openai();
        if (config == null || config.apiKey() == null || config.apiKey().isBlank()) {
            // Fail fast at STARTUP with a clear message, not on the first user request.
            throw new IllegalStateException("AI_PROVIDER=openai but OPENAI_API_KEY is not set");
        }

        // Timeouts: never wait forever. Without a read timeout, a hung provider would keep
        // one of our request threads blocked indefinitely, and enough of those take the app down.
        Duration timeout = Duration.ofSeconds(config.timeoutSeconds() > 0 ? config.timeoutSeconds() : 60);
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout);

        // RestClient.Builder is provided by Spring Boot, pre-configured with its ObjectMapper.
        this.restClient = restClientBuilder
                .baseUrl(config.baseUrl())
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey())
                .build();
    }

    @Override
    public String name() {
        return "openai";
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
            log.warn("OpenAI returned HTTP {}", e.getStatusCode().value());
            throw new AiProviderException("AI provider returned HTTP " + e.getStatusCode().value(), e);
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

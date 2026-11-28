package com.promptguard.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * All AI settings from application.yml (under {@code promptguard.ai}) as ONE typed object.
 *
 * <pre>
 * promptguard:
 *   ai:
 *     routing: openai,mock        ← try OpenAI first, fall back to the mock
 *     default-model: gpt-4o-mini
 *     openai:
 *       base-url: https://api.openai.com/v1
 *       api-key: ...
 *     circuit-breaker: { failure-rate-percent: 50, ... }
 *     cache: { ttl-minutes: 60 }
 *     pricing:
 *       "[gpt-4o-mini]": { input: 0.15, output: 0.60 }
 * </pre>
 *
 * <p>{@code @ConfigurationProperties} binds the YAML into this record at startup:
 * {@code default-model} → {@code defaultModel} (kebab-case → camelCase automatically), and the
 * text "openai,mock" → {@code List.of("openai", "mock")}.
 *
 * @param routing      provider names in the order to try them
 * @param defaultModel used when the client doesn't send a model
 * @param pricing      model name → price, used for cost tracking
 */
@ConfigurationProperties(prefix = "promptguard.ai")
public record AiProperties(List<String> routing, String defaultModel, OpenAi openai,
                           CircuitBreaker circuitBreaker, Cache cache,
                           Map<String, ModelPrice> pricing) {

    /**
     * @param baseUrl any OpenAI-compatible server (OpenAI, Azure, Groq, a local Ollama...)
     * @param apiKey  the company's OpenAI key. Comes from the OPENAI_API_KEY env var, never from code
     */
    public record OpenAi(String baseUrl, String apiKey, int timeoutSeconds) {
    }

    /** USD per ONE MILLION tokens (how providers publish prices). */
    public record ModelPrice(BigDecimal input, BigDecimal output) {
    }

    /**
     * When to stop calling a failing provider.
     *
     * @param failureRatePercent open the circuit when at least this % of recent calls failed
     * @param windowSize         how many recent calls to look at
     * @param minimumCalls       don't judge before this many calls (2 failures of 2 isn't a trend)
     * @param openSeconds        how long to stop calling before testing the provider again
     */
    public record CircuitBreaker(int failureRatePercent, int windowSize, int minimumCalls, int openSeconds) {
    }

    /** @param ttlMinutes how long a cached answer stays valid */
    public record Cache(int ttlMinutes) {
    }

    /** Compact constructor: replace missing values with safe defaults. */
    public AiProperties {
        if (routing == null || routing.isEmpty()) {
            routing = List.of("mock");
        }
        if (circuitBreaker == null) {
            circuitBreaker = new CircuitBreaker(50, 10, 5, 30);
        }
        if (cache == null) {
            cache = new Cache(60);
        }
        if (pricing == null) {
            pricing = Map.of();
        }
    }
}

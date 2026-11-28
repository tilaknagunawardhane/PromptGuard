package com.promptguard.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.Map;

/**
 * All AI settings from application.yml (under {@code promptguard.ai}) as ONE typed object.
 *
 * <pre>
 * promptguard:
 *   ai:
 *     provider: mock
 *     default-model: gpt-4o-mini
 *     openai:
 *       base-url: https://api.openai.com/v1
 *       api-key: ...
 *     pricing:
 *       "[gpt-4o-mini]": { input: 0.15, output: 0.60 }
 * </pre>
 *
 * <p>{@code @ConfigurationProperties} binds the YAML into this record at startup:
 * {@code default-model} → {@code defaultModel} (kebab-case → camelCase automatically).
 * Better than many {@code @Value} strings: typed, grouped, and wrong types fail at startup.
 * Enabled by {@code @ConfigurationPropertiesScan} on PromptGuardApplication.
 *
 * @param provider     which AiProvider bean is active: "mock" or "openai"
 * @param defaultModel used when the client doesn't send a model
 * @param pricing      model name → price, used for cost tracking
 */
@ConfigurationProperties(prefix = "promptguard.ai")
public record AiProperties(String provider, String defaultModel, OpenAi openai, Map<String, ModelPrice> pricing) {

    /**
     * @param baseUrl any OpenAI-compatible server (OpenAI, Azure, Groq, a local Ollama...)
     * @param apiKey  the company's OpenAI key. Comes from the OPENAI_API_KEY env var, never from code
     */
    public record OpenAi(String baseUrl, String apiKey, int timeoutSeconds) {
    }

    /** USD per ONE MILLION tokens (how providers publish prices). */
    public record ModelPrice(BigDecimal input, BigDecimal output) {
    }

    /** Compact constructor: replace missing values with safe defaults. */
    public AiProperties {
        if (pricing == null) {
            pricing = Map.of();
        }
    }
}

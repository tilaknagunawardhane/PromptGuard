package com.promptguard.gateway.provider;

import com.promptguard.gateway.dto.ChatCompletionRequest;

/**
 * Contract for anything that can answer a chat request: OpenAI, a mock, and later Claude, Gemini...
 *
 * <p>This is the <b>Adapter pattern</b>: each implementation adapts a different external API
 * to this one interface. The gateway only knows {@code AiProvider}, so swapping vendors is a
 * configuration change, not a code change.
 *
 * <p>Only ONE implementation is active at a time, chosen by the setting
 * {@code promptguard.ai.provider} (env var {@code AI_PROVIDER}): see {@code @ConditionalOnProperty}
 * on each implementation.
 */
public interface AiProvider {

    /** Short name stored in the audit log, e.g. "mock" or "openai". */
    String name();

    /**
     * Send an (already masked!) request to the AI.
     *
     * @throws AiProviderException if the provider is unreachable or returns an error
     */
    AiResponse complete(ChatCompletionRequest request);
}

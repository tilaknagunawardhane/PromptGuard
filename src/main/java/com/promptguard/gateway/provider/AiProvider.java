package com.promptguard.gateway.provider;

import com.promptguard.gateway.dto.ChatCompletionRequest;

/**
 * Contract for anything that can answer a chat request: OpenAI, a mock, and later Claude, Gemini...
 *
 * <p>This is the <b>Adapter pattern</b>: each implementation adapts a different external API
 * to this one interface. Since Phase 5 several providers can be active at once; AiRouter tries
 * them in the order given by {@code promptguard.ai.routing} (env {@code AI_ROUTING}), e.g.
 * {@code openai,mock} = "OpenAI first, the mock if OpenAI is down".
 */
public interface AiProvider {

    /** Short unique name used in AI_ROUTING and in the audit log, e.g. "mock" or "openai". */
    String name();

    /**
     * Whether this provider has what it needs to work (e.g. an API key).
     * A {@code default} method: implementations get this body unless they override it.
     */
    default boolean isConfigured() {
        return true;
    }

    /**
     * Send an (already masked!) request to the AI.
     *
     * @throws AiProviderException if the provider is unreachable or returns an error
     */
    AiResponse complete(ChatCompletionRequest request);
}

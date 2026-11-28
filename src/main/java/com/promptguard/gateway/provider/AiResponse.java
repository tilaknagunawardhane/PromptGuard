package com.promptguard.gateway.provider;

/**
 * What every provider returns, in OUR format. Each provider translates its own API's
 * answer into this, so the rest of the code never depends on one vendor's JSON.
 *
 * @param content          the assistant's reply text (still masked: contains tokens)
 * @param model            the model that actually answered (used for pricing)
 * @param promptTokens     input tokens the provider charged for
 * @param completionTokens output tokens the provider charged for
 * @param finishReason     why it stopped, e.g. "stop" or "length"
 */
public record AiResponse(String content, String model, int promptTokens, int completionTokens, String finishReason) {
}

package com.promptguard.gateway.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * The response, in OpenAI's exact format:
 * <pre>
 * {
 *   "id": "chatcmpl-pg-1a2b...",
 *   "object": "chat.completion",
 *   "created": 1764316800,
 *   "model": "gpt-4o-mini",
 *   "choices": [ { "index": 0, "message": { "role": "assistant", "content": "..." }, "finish_reason": "stop" } ],
 *   "usage": { "prompt_tokens": 12, "completion_tokens": 30, "total_tokens": 42 }
 * }
 * </pre>
 * Also used to READ OpenAI's response (same shape).
 */
public record ChatCompletionResponse(
        String id,
        String object,
        long created,
        String model,
        List<Choice> choices,
        Usage usage
) {

    public record Choice(int index, ChatMessage message, @JsonProperty("finish_reason") String finishReason) {
    }

    public record Usage(
            @JsonProperty("prompt_tokens") int promptTokens,
            @JsonProperty("completion_tokens") int completionTokens,
            @JsonProperty("total_tokens") int totalTokens) {
    }
}

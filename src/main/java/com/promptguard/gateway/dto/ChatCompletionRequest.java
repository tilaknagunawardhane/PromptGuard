package com.promptguard.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Body of {@code POST /v1/chat/completions}: the SAME format as OpenAI's API, so any
 * OpenAI client library works by changing only its base URL:
 * <pre>
 * {
 *   "model": "gpt-4o-mini",
 *   "messages": [ { "role": "user", "content": "Summarize this: ..." } ],
 *   "temperature": 0.7,
 *   "max_tokens": 500
 * }
 * </pre>
 *
 * <p>Unknown fields (top_p, user, ...) are ignored: Spring Boot's Jackson is configured
 * not to fail on unknown properties. We also re-use this record to CALL OpenAI, because
 * the upstream format is identical.
 *
 * <p>{@code @JsonInclude(NON_NULL)}: when we send this to OpenAI, leave out fields that are null
 * instead of sending {@code "temperature": null}.
 *
 * @param model  optional; the configured default model is used when missing
 * @param stream streaming responses are not supported yet; {@code true} is rejected
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatCompletionRequest(

        String model,

        @NotEmpty(message = "messages must not be empty")
        @Size(max = 100, message = "at most 100 messages")
        List<@Valid ChatMessage> messages,   // @Valid INSIDE the generic: validate each message too

        @DecimalMin("0.0") @DecimalMax("2.0")
        Double temperature,

        // Java naming is camelCase (maxTokens), OpenAI's JSON is snake_case (max_tokens).
        // @JsonProperty maps between the two.
        @JsonProperty("max_tokens")
        @Positive
        Integer maxTokens,

        Boolean stream
) {

    /** A copy with different model and messages: used to build the masked upstream request. */
    public ChatCompletionRequest with(String newModel, List<ChatMessage> newMessages) {
        return new ChatCompletionRequest(newModel, newMessages, temperature, maxTokens, null);
    }
}

package com.promptguard.gateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One chat message, in the exact JSON shape OpenAI uses:
 * <pre>{ "role": "user", "content": "Hello!" }</pre>
 *
 * <p>Limitation: OpenAI also allows {@code content} to be an ARRAY of parts (text + images).
 * We only support plain text; an array makes the JSON unreadable for us → 400.
 */
public record ChatMessage(

        @NotBlank(message = "role is required")
        @Pattern(regexp = "system|developer|user|assistant", message = "role must be system, developer, user or assistant")
        String role,

        @NotNull(message = "content is required")
        @Size(max = 50_000, message = "content must be at most 50000 characters")
        String content
) {
}

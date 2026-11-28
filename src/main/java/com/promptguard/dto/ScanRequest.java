package com.promptguard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/v1/scan}:
 * <pre>{ "text": "My card is 4111 1111 1111 1111, email me at john@acme.com" }</pre>
 *
 * <p>The size limit protects the server: without it, someone could send a 1 GB string
 * and make the regex engine work for minutes (a simple denial-of-service).
 */
public record ScanRequest(

        @NotBlank(message = "text is required")
        @Size(max = 50_000, message = "text must be at most 50000 characters")   // _ in numbers = readability only
        String text
) {
}

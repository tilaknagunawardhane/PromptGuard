package com.promptguard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/keywords}: {@code { "keyword": "Project Falcon" }} */
public record KeywordRequest(
        @NotBlank(message = "keyword is required")
        @Size(min = 2, max = 100, message = "keyword must be 2 to 100 characters")
        String keyword
) {
}

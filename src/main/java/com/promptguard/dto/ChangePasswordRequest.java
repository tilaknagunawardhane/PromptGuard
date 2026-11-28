package com.promptguard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/v1/me/password}.
 *
 * @param currentPassword required if you already have a password (empty for the first one)
 * @param newPassword     10–72 characters. Why 72? BCrypt only uses the first 72 BYTES of a password;
 *                        anything longer would be silently ignored, so we refuse it instead.
 */
public record ChangePasswordRequest(
        String currentPassword,

        @NotBlank(message = "newPassword is required")
        @Size(min = 10, max = 72, message = "newPassword must be 10 to 72 characters")
        String newPassword
) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[***]";
    }
}

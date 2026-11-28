package com.promptguard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/v1/auth/login}: {@code { "email": "...", "password": "..." }} */
public record LoginRequest(
        @NotBlank(message = "email is required") @Size(max = 255) String email,
        @NotBlank(message = "password is required") @Size(max = 200) String password
) {

    /** Never print the password, e.g. if this object ends up in a log line. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}

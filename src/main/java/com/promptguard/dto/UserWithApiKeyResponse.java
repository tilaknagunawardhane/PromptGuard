package com.promptguard.dto;

/**
 * Returned ONLY when a user is created or their key is rotated.
 * This is the one and only time the plain API key is ever visible. The server keeps
 * just its hash, so if the user loses it, an admin must rotate (issue a new one).
 */
public record UserWithApiKeyResponse(UserResponse user, String apiKey, String warning) {

    public static UserWithApiKeyResponse of(UserResponse user, String apiKey) {
        return new UserWithApiKeyResponse(user, apiKey,
                "Store this API key now. It will not be shown again.");
    }
}

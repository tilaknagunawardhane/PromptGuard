package com.promptguard.dto;

import java.time.Instant;

/**
 * Successful login: the session token (send as {@code Authorization: Bearer pgs_...}),
 * when it expires, and who you are (so the dashboard knows which tabs to show).
 */
public record LoginResponse(String token, Instant expiresAt, UserResponse user) {
}

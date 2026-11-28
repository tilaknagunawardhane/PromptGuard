package com.promptguard.dto;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.entity.Team;

import java.time.Instant;

/**
 * JSON for a user. Note what is NOT here: passwordHash and apiKeyHash.
 * This is the main reason we never return entities directly.
 */
public record UserResponse(Long id, String email, String fullName, Role role,
                           Long teamId, String teamName, boolean active, Instant createdAt) {

    /**
     * Must be called INSIDE a transaction: {@code team.getName()} loads the lazy Team from the
     * DB. Outside a transaction that would throw LazyInitializationException.
     */
    public static UserResponse from(AppUser user) {
        Team team = user.getTeam();
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                team == null ? null : team.getId(),
                team == null ? null : team.getName(),
                user.isActive(),
                user.getCreatedAt());
    }
}

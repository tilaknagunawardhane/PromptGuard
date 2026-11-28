package com.promptguard.dto;

import com.promptguard.entity.Team;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The JSON we send back for a team:
 * <pre>{ "id": 1, "name": "Engineering", "monthlyBudgetUsd": 500.0000, "createdAt": "2026-11-28T10:00:00Z" }</pre>
 *
 * <p>We return this DTO instead of the {@link Team} entity so the API shape is under our
 * control and never leaks internal fields.
 */
public record TeamResponse(Long id, String name, BigDecimal monthlyBudgetUsd, Instant createdAt) {

    /**
     * A static "factory" method: converts an entity into a response.
     * {@code static} because it doesn't need an existing TeamResponse object to run.
     * Usage: {@code TeamResponse.from(team)} or as a method reference {@code TeamResponse::from}.
     */
    public static TeamResponse from(Team team) {
        return new TeamResponse(
                team.getId(),
                team.getName(),
                team.getMonthlyBudgetUsd(),
                team.getCreatedAt());
    }
}

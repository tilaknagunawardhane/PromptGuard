package com.promptguard.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * {@code GET /api/v1/teams/{id}/budget}:
 * <pre>
 * { "teamId": 2, "teamName": "Support", "unlimited": false, "monthlyBudgetUsd": 200.0000,
 *   "spentThisMonthUsd": 12.5, "remainingUsd": 187.5, "percentUsed": 6.25, "periodStart": "2026-11-01T00:00:00Z" }
 * </pre>
 *
 * @param unlimited    true when the budget is 0 (0 means "no limit")
 * @param remainingUsd null when unlimited
 * @param percentUsed  null when unlimited
 */
public record BudgetStatus(
        Long teamId,
        String teamName,
        boolean unlimited,
        BigDecimal monthlyBudgetUsd,
        BigDecimal spentThisMonthUsd,
        BigDecimal remainingUsd,
        BigDecimal percentUsed,
        Instant periodStart
) {
}

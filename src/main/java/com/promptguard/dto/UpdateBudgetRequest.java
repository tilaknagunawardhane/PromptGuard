package com.promptguard.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Body of {@code PUT /api/v1/teams/{id}/budget}: {@code { "monthlyBudgetUsd": 250.00 }}. 0 = unlimited. */
public record UpdateBudgetRequest(
        @NotNull(message = "monthlyBudgetUsd is required")
        @PositiveOrZero(message = "monthlyBudgetUsd cannot be negative")
        @Digits(integer = 8, fraction = 4, message = "monthlyBudgetUsd is too large or has too many decimals")
        BigDecimal monthlyBudgetUsd
) {
}

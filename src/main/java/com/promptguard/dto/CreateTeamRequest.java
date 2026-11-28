package com.promptguard.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * The JSON body a client sends to create a team:
 * <pre>{ "name": "Engineering", "monthlyBudgetUsd": 500.00 }</pre>
 *
 * <p>A {@code record} is a short way to write an immutable data class: Java generates the
 * constructor, the accessors {@code name()} / {@code monthlyBudgetUsd()}, equals, hashCode, toString.
 *
 * <p>The annotations are validation rules. They only run when the controller marks the
 * parameter with {@code @Valid}. If a rule fails, Spring throws
 * {@code MethodArgumentNotValidException} → our handler returns HTTP 400.
 */
public record CreateTeamRequest(

        @NotBlank(message = "name is required")
        @Size(max = 100, message = "name must be at most 100 characters")
        String name,

        @NotNull(message = "monthlyBudgetUsd is required")
        @PositiveOrZero(message = "monthlyBudgetUsd cannot be negative")
        @Digits(integer = 8, fraction = 4, message = "monthlyBudgetUsd is too large or has too many decimals")
        BigDecimal monthlyBudgetUsd
) {
}

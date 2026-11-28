package com.promptguard.gateway;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CostCalculatorTest {

    private final CostCalculator calculator = new CostCalculator(new AiProperties(java.util.List.of("mock"), "gpt-4o-mini", null, null, null, Map.of(
            "gpt-4o", new AiProperties.ModelPrice(new BigDecimal("2.50"), new BigDecimal("10.00")),
            "gpt-4o-mini", new AiProperties.ModelPrice(new BigDecimal("0.15"), new BigDecimal("0.60")))));

    @Test
    void exactModelMatch() {
        // 1M input × 2.50 + 500k output × 10.00 = 2.50 + 5.00 = 7.50
        assertThat(calculator.cost("gpt-4o", 1_000_000, 500_000)).hasValueSatisfying(
                cost -> assertThat(cost).isEqualByComparingTo("7.50"));
    }

    @Test
    void datedModelNameMatchesLongestPrefix() {
        // must pick gpt-4o-mini (0.15), NOT gpt-4o (2.50), even though both are prefixes
        assertThat(calculator.cost("gpt-4o-mini-2024-07-18", 1_000_000, 0)).hasValueSatisfying(
                cost -> assertThat(cost).isEqualByComparingTo("0.15"));
    }

    @Test
    void unknownModelHasNoCostRatherThanZero() {
        assertThat(calculator.cost("some-other-model", 100, 100)).isEmpty();
        assertThat(calculator.cost(null, 100, 100)).isEmpty();
    }
}

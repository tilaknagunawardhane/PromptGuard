package com.promptguard.gateway;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;

/**
 * Turns token counts into money:
 * <pre>
 *   cost = promptTokens × inputPrice / 1,000,000  +  completionTokens × outputPrice / 1,000,000
 * </pre>
 *
 * <p>Model matching: providers often answer with a dated name ("gpt-4o-mini-2024-07-18") while
 * prices are listed under "gpt-4o-mini". We use an exact match first, then the LONGEST price
 * key the model name starts with. Longest, so "gpt-4o-mini-..." matches "gpt-4o-mini", not "gpt-4o".
 */
@Component
public class CostCalculator {

    private static final BigDecimal ONE_MILLION = BigDecimal.valueOf(1_000_000);

    private final Map<String, AiProperties.ModelPrice> pricing;

    public CostCalculator(AiProperties properties) {
        this.pricing = properties.pricing();
    }

    /**
     * @return the cost in USD, or empty if we have no price for this model
     *         (unknown ≠ free, so we don't pretend it's zero)
     */
    public Optional<BigDecimal> cost(String model, int promptTokens, int completionTokens) {
        return findPrice(model).map(price -> {
            BigDecimal input = price.input().multiply(BigDecimal.valueOf(promptTokens));
            BigDecimal output = price.output().multiply(BigDecimal.valueOf(completionTokens));
            // BigDecimal division needs a scale + rounding mode: 1/3 has infinite decimals,
            // so without them divide() would throw ArithmeticException.
            return input.add(output).divide(ONE_MILLION, 6, RoundingMode.HALF_UP);
        });
    }

    Optional<AiProperties.ModelPrice> findPrice(String model) {
        if (model == null) {
            return Optional.empty();
        }
        AiProperties.ModelPrice exact = pricing.get(model);
        if (exact != null) {
            return Optional.of(exact);
        }
        return pricing.entrySet().stream()
                .filter(e -> model.startsWith(e.getKey()))
                .max(Comparator.comparingInt(e -> e.getKey().length()))   // longest matching key
                .map(Map.Entry::getValue);
    }
}

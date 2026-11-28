package com.promptguard.limits;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The team spent its monthly AI budget → HTTP 429 with OpenAI's {@code insufficient_quota} type
 * (what OpenAI itself returns when an account runs out of credit).
 */
public class BudgetExceededException extends RuntimeException {

    public BudgetExceededException(String teamName, BigDecimal budget, BigDecimal spent) {
        super("Team '" + teamName + "' has used its monthly AI budget ($" + money(spent)
                + " of $" + money(budget) + "). Ask your team admin to raise it.");
    }

    /**
     * Show money to people as dollars and cents. The database keeps 4–6 decimals for accuracy
     * ("1.500000"), but that's noise in a message. Found in the live test.
     */
    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}

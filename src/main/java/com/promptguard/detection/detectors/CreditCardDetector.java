package com.promptguard.detection.detectors;

import com.promptguard.detection.RegexDetector;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Finds credit/debit card numbers such as {@code 4111 1111 1111 1111} or {@code 5500-0000-0000-0004}.
 *
 * <p>Two steps:
 * <ol>
 *   <li><b>Regex</b>: 13 to 19 digits, optionally separated by spaces or dashes.</li>
 *   <li><b>Luhn checksum</b>: every real card number passes it, while ~90% of random digit
 *       sequences fail it. This removes most false positives (order numbers, IDs...).</li>
 * </ol>
 */
@Component
public class CreditCardDetector extends RegexDetector {

    /*
     * (?<!\d)          not preceded by a digit (don't start mid-number)
     * (?:\d[ -]?){12,18}  12–18 times: a digit, optionally followed by a space or dash
     * \d               the last digit (so the match never ends with a separator)
     * (?!\d)           not followed by a digit
     * Total: 13–19 digits.
     */
    private static final Pattern CARD = Pattern.compile("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");

    public CreditCardDetector() {
        super(DetectorType.CREDIT_CARD, CARD);
    }

    @Override
    protected boolean isValid(String match) {
        String digits = match.replaceAll("[ -]", "");   // "4111 1111..." → "41111111..."
        return digits.length() >= 13 && digits.length() <= 19 && passesLuhn(digits);
    }

    /**
     * The Luhn algorithm (used by every card network):
     * <ol>
     *   <li>Start from the RIGHTMOST digit and move left.</li>
     *   <li>Double every SECOND digit. If doubling gives more than 9, subtract 9.</li>
     *   <li>Add everything up. If the total is divisible by 10, the number is valid.</li>
     * </ol>
     * Example "4539 1488 0343 6467" → sum = 80 → 80 % 10 == 0 → valid.
     *
     * <p>{@code static}: needs no object state, just input → output.
     * {@code public} so tests can check it directly.
     *
     * @param digits only digit characters
     */
    public static boolean passesLuhn(String digits) {
        int sum = 0;
        boolean doubleIt = false;                        // the rightmost digit is NOT doubled
        for (int i = digits.length() - 1; i >= 0; i--) { // walk right → left
            int d = digits.charAt(i) - '0';              // char '7' → int 7 (characters are numbers underneath)
            if (doubleIt) {
                d = d * 2;
                if (d > 9) {
                    d = d - 9;                           // same as adding the two digits: 16 → 1+6 = 7
                }
            }
            sum += d;
            doubleIt = !doubleIt;                        // alternate: no, yes, no, yes...
        }
        return sum % 10 == 0;                            // % = remainder after division
    }
}

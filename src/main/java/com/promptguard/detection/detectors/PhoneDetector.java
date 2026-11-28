package com.promptguard.detection.detectors;

import com.promptguard.detection.RegexDetector;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Finds phone numbers in two common shapes:
 * <ul>
 *   <li>International, starting with {@code +}: {@code +1 555 123 4567}, {@code +94 77-123-4567}, {@code +44 (20) 7946 0958}</li>
 *   <li>Local 3-3-4 with separators: {@code (555) 123-4567}, {@code 077 123 4567}, {@code 555.123.4567}</li>
 * </ul>
 *
 * <p>We deliberately require a {@code +} or separators. A plain run of digits like
 * {@code 5551234567} could be an order number, an amount or a timestamp, and flagging
 * those would annoy users (a "false positive"). Detection is always a trade-off between
 * catching everything and not raising false alarms.
 */
@Component
public class PhoneDetector extends RegexDetector {

    private static final Pattern PHONE = Pattern.compile(
            // international: not preceded by a letter/digit/+, then +CC and 2–5 groups of digits.
            // Each group is EITHER "(20)" (brackets as a pair) OR plain digits "20".
            // (An earlier version allowed "\(?\d+\)?", which let a stray ")" from the
            //  surrounding sentence be swallowed: "(call +1 555 123 4567)" lost its ")".)
            "(?<![\\w+])\\+\\d{1,3}(?:[ .-]?(?:\\(\\d{1,4}\\)|\\d{1,4})){2,5}(?!\\w)"
            + "|"   // OR
            // local: optional (area), separator, 3 digits, separator, 4 digits
            + "\\(?\\b\\d{3}\\)?[ .-]\\d{3}[ .-]\\d{4}\\b");

    private static final int MIN_DIGITS = 7;
    private static final int MAX_DIGITS = 15;   // international standard (E.164) maximum

    public PhoneDetector() {
        super(DetectorType.PHONE, PHONE);
    }

    /** The regex is loose about grouping, so also check the total number of digits. */
    @Override
    protected boolean isValid(String match) {
        long digitCount = match.chars()                 // IntStream of character codes
                .filter(Character::isDigit)              // keep only 0-9
                .count();
        return digitCount >= MIN_DIGITS && digitCount <= MAX_DIGITS;
    }
}

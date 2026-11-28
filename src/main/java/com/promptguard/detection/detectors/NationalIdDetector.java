package com.promptguard.detection.detectors;

import com.promptguard.detection.RegexDetector;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Finds government ID numbers. Currently: US Social Security Numbers ({@code 123-45-6789}).
 *
 * <p>SSN rules built into the regex with "negative lookaheads" {@code (?!...)}
 * ("the next characters must NOT be..."):
 * <pre>
 *   (?!000|666|9\d{2})\d{3}   area number: never 000, 666 or 900–999
 *   -(?!00)\d{2}              group number: never 00
 *   -(?!0000)\d{4}            serial number: never 0000
 * </pre>
 *
 * <p>Exercise: add your own country's ID format as another {@code |} alternative.
 */
@Component
public class NationalIdDetector extends RegexDetector {

    private static final Pattern NATIONAL_ID =
            Pattern.compile("\\b(?!000|666|9\\d{2})\\d{3}-(?!00)\\d{2}-(?!0000)\\d{4}\\b");

    public NationalIdDetector() {
        super(DetectorType.NATIONAL_ID, NATIONAL_ID);
    }
}

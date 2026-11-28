package com.promptguard.detection;

import com.promptguard.entity.DetectorType;

import java.util.Objects;

/**
 * One piece of sensitive data found in a text.
 *
 * <p>Example: in {@code "mail john@acme.com now"} the email is found at
 * {@code start = 5}, {@code end = 18}, {@code value = "john@acme.com"}.
 * {@code end} is EXCLUSIVE (like {@code String.substring(start, end)}), so
 * {@code text.substring(5, 18)} returns exactly the value.
 *
 * @param type  what kind of data it is (EMAIL, CREDIT_CARD...)
 * @param start index of the first character in the original text
 * @param end   index AFTER the last character
 * @param value the sensitive text itself
 */
public record Detection(DetectorType type, int start, int end, String value) {

    /**
     * A "compact constructor": runs BEFORE the fields are set, so a Detection
     * can never exist in an invalid state. Fail fast: a bad object is rejected
     * where it's created, not three classes later where it's hard to debug.
     */
    public Detection {
        Objects.requireNonNull(type, "type must not be null");   // throws NullPointerException
        Objects.requireNonNull(value, "value must not be null");
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("invalid range: start=" + start + ", end=" + end);
        }
    }

    /** Number of characters covered. */
    public int length() {
        return end - start;
    }

    /** True if the two detections share at least one character. */
    public boolean overlaps(Detection other) {
        return this.start < other.end && other.start < this.end;
    }

    /**
     * A record's automatic toString() would print the VALUE, so a single log line like
     * {@code log.debug("found {}", detection)} would write a credit card number into the logs.
     * We override it to hide the value. Security by default.
     */
    @Override
    public String toString() {
        return "Detection[type=" + type + ", start=" + start + ", end=" + end + ", value=***]";
    }
}

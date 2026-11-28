package com.promptguard.detection;

import com.promptguard.entity.DetectorType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared code for every detector that works with a regular expression.
 *
 * <p>{@code abstract} = you can't create a RegexDetector directly ({@code new RegexDetector()}
 * is a compile error). It's an incomplete class that subclasses finish. Each subclass only
 * provides its pattern (and optionally extra validation); the matching loop below is
 * written ONCE here instead of five times.
 *
 * <p>This is the <b>Template Method pattern</b>: {@link #detect(String)} is the fixed
 * "template" algorithm, and {@link #isValid(String)} is a "hook" step subclasses may override.
 * Example: {@code CreditCardDetector} overrides isValid() to run the Luhn checksum.
 */
public abstract class RegexDetector implements Detector {

    private final DetectorType type;
    private final Pattern pattern;

    /**
     * {@code protected}: only subclasses can call this constructor.
     *
     * @param pattern a COMPILED regex. Compiling is slow, so each detector compiles its
     *                pattern once (in a static field) and reuses it for every request.
     *                A compiled Pattern is immutable and safe to share between threads.
     */
    protected RegexDetector(DetectorType type, Pattern pattern) {
        this.type = Objects.requireNonNull(type);
        this.pattern = Objects.requireNonNull(pattern);
    }

    @Override
    public DetectorType type() {
        return type;
    }

    /**
     * The template algorithm. {@code final} so subclasses can't change the loop,
     * only the hook ({@link #isValid}).
     */
    @Override
    public final List<Detection> detect(String text) {
        Objects.requireNonNull(text, "text must not be null");

        List<Detection> found = new ArrayList<>();
        // A Matcher walks through the text finding matches one by one.
        // Unlike Pattern, a Matcher holds state, so we create a new one per call.
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {                 // find() = move to the next match; false when none left
            String value = matcher.group();      // the matched text
            if (isValid(value)) {
                found.add(new Detection(type, matcher.start(), matcher.end(), value));
            }
        }
        return found;
    }

    /**
     * Hook: extra check after the regex matched. By default every match is accepted.
     * Subclasses override it when a regex alone isn't enough.
     */
    protected boolean isValid(String match) {
        return true;
    }
}

package com.promptguard.detection;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reversible masking: the standout feature of PromptGuard.
 *
 * <pre>
 *   mask("Call john@acme.com")        → "Call &lt;EMAIL_1&gt;"   + { &lt;EMAIL_1&gt; → john@acme.com }
 *        ... send to the AI, AI answers "I emailed &lt;EMAIL_1&gt; for you" ...
 *   unmask("I emailed &lt;EMAIL_1&gt;...") → "I emailed john@acme.com for you"
 * </pre>
 * The AI never sees the real email, yet the user gets a complete, useful answer.
 *
 * <p>The actual masking algorithm lives in {@link MaskingContext}, which holds the token state.
 * Use {@link #mask} for a single text, or {@link #newContext()} to mask several texts
 * with shared numbering (all messages of one chat request).
 *
 * <p>This class has no changing fields (only a constant Pattern), so it is "stateless":
 * one shared bean is safe to use from many request threads at the same time.
 */
@Service
public class MaskingService {

    /** Anything shaped like a token: {@code <} + UPPER_CASE_NAME + {@code _} + number + {@code >}. */
    private static final Pattern TOKEN = Pattern.compile("<[A-Z_]+_\\d+>");

    /** A fresh context for masking several related texts. One per request. */
    public MaskingContext newContext() {
        return new MaskingContext();
    }

    /**
     * Mask a single text (convenience for one-off use).
     *
     * @param detections non-overlapping detections sorted by start (as returned by DetectionService)
     */
    public MaskingResult mask(String text, List<Detection> detections) {
        return newContext().mask(text, detections);
    }

    /**
     * ONE-WAY removal: replace each detection with {@code [REDACTED_<TYPE>]}. Unlike {@link #mask},
     * nothing is remembered, so nothing can be restored. Used for sensitive data that appears
     * in the AI's ANSWER (response scanning).
     *
     * <p>The label can't be mistaken for a token: tokens look like {@code <EMAIL_1>}, labels like
     * {@code [REDACTED_EMAIL]}, so {@link #unmask} leaves labels alone.
     *
     * @param detections non-overlapping, sorted by start
     */
    public String redact(String text, List<Detection> detections) {
        Objects.requireNonNull(text, "text must not be null");
        StringBuilder out = new StringBuilder(text.length());
        int cursor = 0;
        for (Detection d : detections) {
            if (d.start() < cursor) {
                throw new IllegalArgumentException("detections must be sorted and non-overlapping");
            }
            out.append(text, cursor, d.start()).append("[REDACTED_").append(d.type().name()).append(']');
            cursor = d.end();
        }
        return out.append(text, cursor, text.length()).toString();
    }

    /**
     * Put the original values back into a text (normally the AI's answer).
     *
     * <p>We scan the text ONCE for anything shaped like a token and swap each one using the map.
     * A simpler loop of {@code text.replace(token, value)} for every token has a subtle bug:
     * if a restored value happened to contain text like {@code <PHONE_1>}, the next loop
     * iteration would replace inside it. One pass never looks at text it already restored.
     *
     * <p>Brackets on both sides also mean {@code <EMAIL_1>} can never match inside {@code <EMAIL_10>}.
     * Tokens the AI invented (not in the map) are left unchanged.
     */
    public String unmask(String text, Map<String, String> tokenToValue) {
        Objects.requireNonNull(text, "text must not be null");
        Objects.requireNonNull(tokenToValue, "tokenToValue must not be null");
        if (tokenToValue.isEmpty()) {
            return text;   // nothing to restore: skip the work
        }

        // replaceAll with a function: for each match, return what to put in its place.
        // quoteReplacement: a value containing "$" or "\" would otherwise be read as a
        // special replacement instruction and break (e.g. a password like "pa$$word").
        return TOKEN.matcher(text).replaceAll(match -> {
            String original = tokenToValue.getOrDefault(match.group(), match.group());
            return Matcher.quoteReplacement(original);
        });
    }
}

package com.promptguard.detection;

import com.promptguard.entity.DetectorType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Masking state shared across SEVERAL texts of one request.
 *
 * <p>Why? A chat request has many messages:
 * <pre>
 *   system: "You are a support agent."
 *   user:   "Customer john@acme.com is angry"
 *   user:   "Write a reply to john@acme.com"
 * </pre>
 * If each message were masked separately, the counters would restart and the AI might see
 * {@code <EMAIL_1>} for two DIFFERENT people, or two tokens for the same person. One context
 * per request keeps numbering and "same value → same token" consistent across all messages.
 *
 * <p><b>Not thread-safe, on purpose:</b> it has changing fields (the maps). Create a new one per
 * request with {@link MaskingService#newContext()} and never share it between requests.
 * (Contrast with MaskingService: stateless, so one shared instance is safe.)
 */
public final class MaskingContext {   // final: nobody can subclass and change its behavior

    private final Map<String, String> valueToToken = new HashMap<>();
    private final Map<String, String> tokenToValue = new LinkedHashMap<>();
    private final Map<DetectorType, Integer> counters = new EnumMap<>(DetectorType.class);

    /** Package-private: only MaskingService (same package) creates contexts. */
    MaskingContext() {
    }

    /**
     * Mask one text, continuing the numbering from earlier texts in this context.
     *
     * @param detections non-overlapping detections sorted by start
     * @return the masked text; its {@code tokenToValue} holds only the tokens used in THIS text
     */
    public MaskingResult mask(String text, List<Detection> detections) {
        Objects.requireNonNull(text, "text must not be null");
        Objects.requireNonNull(detections, "detections must not be null");

        // StringBuilder: building a String piece by piece. Strings are immutable, so
        // "s = s + x" in a loop would create a brand-new String every time (slow).
        StringBuilder masked = new StringBuilder(text.length());
        Map<String, String> usedHere = new LinkedHashMap<>();
        List<MaskedSpan> spans = new ArrayList<>();

        int cursor = 0;   // how far into the original text we've copied
        for (Detection d : detections) {
            if (d.start() < cursor) {
                // Our own rule was broken by the caller: fail loudly instead of corrupting text.
                throw new IllegalArgumentException("detections must be sorted and non-overlapping");
            }

            // 1. Copy the normal text between the previous detection and this one.
            masked.append(text, cursor, d.start());

            // 2. Reuse the token if we've seen this value (in ANY text of this context);
            //    otherwise create the next one. computeIfAbsent = "get, or compute and store".
            String token = valueToToken.computeIfAbsent(d.value(), value -> {
                int number = counters.merge(d.type(), 1, Integer::sum);   // add 1 (start at 1)
                String newToken = "<" + d.type().name() + "_" + number + ">";
                tokenToValue.put(newToken, value);
                return newToken;
            });

            // 3. Write the token instead of the value.
            masked.append(token);
            usedHere.put(token, d.value());
            spans.add(new MaskedSpan(d.type(), d.start(), d.end(), token));
            cursor = d.end();
        }
        // 4. Copy whatever is left after the last detection.
        masked.append(text, cursor, text.length());

        return new MaskingResult(masked.toString(), usedHere, spans);
    }

    /** Every token created in this context so far → original value. Needed to unmask the AI answer. */
    public Map<String, String> tokenToValue() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(tokenToValue));
    }

    /** Hide secret values from logs. */
    @Override
    public String toString() {
        return "MaskingContext[tokens=" + tokenToValue.keySet() + "]";
    }
}

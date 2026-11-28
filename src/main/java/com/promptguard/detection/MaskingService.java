package com.promptguard.detection;

import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
 * <p>Rules:
 * <ul>
 *   <li>Numbering is per type: {@code <EMAIL_1>, <EMAIL_2>, <PHONE_1>}.</li>
 *   <li>The SAME value always gets the SAME token, so the AI can still tell that two mentions
 *       are the same person (important for a sensible answer).</li>
 * </ul>
 *
 * <p>This class has no changing fields (only a constant Pattern), so it is "stateless": all data lives in local variables of each
 * call. That makes one shared bean safe to use from many request threads at the same time.
 */
@Service
public class MaskingService {

    /**
     * @param text       the original text
     * @param detections non-overlapping detections sorted by start (as returned by DetectionService)
     */
    public MaskingResult mask(String text, List<Detection> detections) {
        Objects.requireNonNull(text, "text must not be null");
        Objects.requireNonNull(detections, "detections must not be null");

        // StringBuilder: building a String piece by piece. Strings are immutable, so
        // "s = s + x" in a loop would create a brand-new String every time (slow).
        StringBuilder masked = new StringBuilder(text.length());

        Map<String, String> valueToToken = new HashMap<>();          // "john@acme.com" → "<EMAIL_1>"
        Map<String, String> tokenToValue = new LinkedHashMap<>();    // "<EMAIL_1>" → "john@acme.com"
        Map<DetectorType, Integer> counters = new EnumMap<>(DetectorType.class); // EMAIL → 2
        List<MaskedSpan> spans = new ArrayList<>();

        int cursor = 0;   // how far into the original text we've copied
        for (Detection d : detections) {
            if (d.start() < cursor) {
                // Our own rule was broken by the caller: fail loudly instead of corrupting text.
                throw new IllegalArgumentException("detections must be sorted and non-overlapping");
            }

            // 1. Copy the normal text between the previous detection and this one.
            masked.append(text, cursor, d.start());

            // 2. Reuse the token if we've seen this value; otherwise create the next one.
            //    computeIfAbsent: "get the value for this key, or compute and store it if missing".
            String token = valueToToken.computeIfAbsent(d.value(), value -> {
                int number = counters.merge(d.type(), 1, Integer::sum);   // add 1 (start at 1)
                String newToken = "<" + d.type().name() + "_" + number + ">";
                tokenToValue.put(newToken, value);
                return newToken;
            });

            // 3. Write the token instead of the value.
            masked.append(token);
            spans.add(new MaskedSpan(d.type(), d.start(), d.end(), token));
            cursor = d.end();
        }
        // 4. Copy whatever is left after the last detection.
        masked.append(text, cursor, text.length());

        return new MaskingResult(masked.toString(), tokenToValue, spans);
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

    /** Anything shaped like a token: {@code <} + UPPER_CASE_NAME + {@code _} + number + {@code >}. */
    private static final Pattern TOKEN = Pattern.compile("<[A-Z_]+_\\d+>");
}

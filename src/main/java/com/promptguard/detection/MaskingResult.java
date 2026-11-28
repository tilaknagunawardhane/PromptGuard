package com.promptguard.detection;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The output of {@link MaskingService#mask}.
 *
 * <p>Example for {@code "Email john@acme.com or jane@acme.com"}:
 * <pre>
 *   maskedText    = "Email &lt;EMAIL_1&gt; or &lt;EMAIL_2&gt;"
 *   tokenToValue  = { "&lt;EMAIL_1&gt;" → "john@acme.com", "&lt;EMAIL_2&gt;" → "jane@acme.com" }
 *   spans         = [ (EMAIL, 6, 19, "&lt;EMAIL_1&gt;"), (EMAIL, 23, 36, "&lt;EMAIL_2&gt;") ]
 * </pre>
 *
 * <p>{@code tokenToValue} is the SECRET part: it's needed to restore the AI's answer,
 * so it stays in server memory for one request only and is never stored or returned.
 *
 * @param maskedText   text safe to send to an AI provider
 * @param tokenToValue token → original value (for unmasking)
 * @param spans        what was replaced and where (safe to share)
 */
public record MaskingResult(String maskedText, Map<String, String> tokenToValue, List<MaskedSpan> spans) {

    /**
     * Defensive copies: if the caller later changes the map/list it passed in,
     * this result must not change. Records are only truly immutable if their
     * fields are immutable too.
     * LinkedHashMap keeps insertion order (<EMAIL_1> before <EMAIL_2>); unmodifiableMap blocks changes.
     */
    public MaskingResult {
        tokenToValue = Collections.unmodifiableMap(new LinkedHashMap<>(tokenToValue));
        spans = List.copyOf(spans);
    }

    /** True if nothing was masked. */
    public boolean isUnchanged() {
        return spans.isEmpty();
    }

    /** Hide the secret values from logs (same reason as in Detection). */
    @Override
    public String toString() {
        return "MaskingResult[maskedText=" + maskedText + ", tokens=" + tokenToValue.keySet() + "]";
    }
}

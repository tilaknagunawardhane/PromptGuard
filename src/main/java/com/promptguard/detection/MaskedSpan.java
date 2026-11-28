package com.promptguard.detection;

import com.promptguard.entity.DetectorType;

/**
 * Where a value was in the ORIGINAL text and which token replaced it.
 * Contains no sensitive value, so it is safe to return to clients and to log.
 *
 * @param type  kind of data
 * @param start position in the original text
 * @param end   position after the value in the original text (exclusive)
 * @param token the replacement, e.g. {@code <EMAIL_1>}
 */
public record MaskedSpan(DetectorType type, int start, int end, String token) {
}

package com.promptguard.dto;

import com.promptguard.detection.MaskedSpan;
import com.promptguard.entity.DetectorType;

import java.util.List;
import java.util.Map;

/**
 * Response of {@code POST /api/v1/scan}:
 * <pre>
 * {
 *   "maskedText": "My card is &lt;CREDIT_CARD_1&gt;, email me at &lt;EMAIL_1&gt;",
 *   "detectionCount": 2,
 *   "countsByType": { "EMAIL": 1, "CREDIT_CARD": 1 },
 *   "detections": [
 *     { "type": "CREDIT_CARD", "start": 11, "end": 30, "token": "&lt;CREDIT_CARD_1&gt;" },
 *     { "type": "EMAIL",       "start": 44, "end": 57, "token": "&lt;EMAIL_1&gt;" }
 *   ]
 * }
 * </pre>
 * Deliberately does NOT echo the original sensitive values back.
 * The client already has them, and responses often end up in logs or browser history.
 */
public record ScanResponse(
        String maskedText,
        int detectionCount,
        Map<DetectorType, Long> countsByType,
        List<MaskedSpan> detections
) {
}

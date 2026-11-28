package com.promptguard.dto;

import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Response of {@code POST /api/v1/scan}:
 * <pre>
 * {
 *   "decision": "BLOCK",
 *   "blockedBy": ["CREDIT_CARD"],
 *   "maskedText": "My card is &lt;CREDIT_CARD_1&gt;, email me at &lt;EMAIL_1&gt;",
 *   "detectionCount": 2,
 *   "countsByType": { "EMAIL": 1, "CREDIT_CARD": 1 },
 *   "detections": [
 *     { "type": "CREDIT_CARD", "start": 11, "end": 30, "action": "BLOCK", "token": "&lt;CREDIT_CARD_1&gt;" },
 *     { "type": "EMAIL",       "start": 44, "end": 57, "action": "MASK",  "token": "&lt;EMAIL_1&gt;" }
 *   ]
 * }
 * </pre>
 * Deliberately does NOT echo the original sensitive values back.
 *
 * @param decision  overall result: what the gateway WOULD do with this prompt
 * @param blockedBy data types that caused a BLOCK (empty if not blocked)
 */
public record ScanResponse(
        PolicyAction decision,
        Set<DetectorType> blockedBy,
        String maskedText,
        int detectionCount,
        Map<DetectorType, Long> countsByType,
        List<DetectionResult> detections
) {
}

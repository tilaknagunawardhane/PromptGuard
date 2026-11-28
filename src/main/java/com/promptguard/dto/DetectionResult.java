package com.promptguard.dto;

import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;

/**
 * One finding in the /scan response.
 *
 * @param action what the policy decided for this finding
 * @param token  the replacement token, or {@code null} when action is ALLOW (value left as-is)
 */
public record DetectionResult(DetectorType type, int start, int end, PolicyAction action, String token) {
}

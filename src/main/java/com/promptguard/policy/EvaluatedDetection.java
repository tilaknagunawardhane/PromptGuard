package com.promptguard.policy;

import com.promptguard.detection.Detection;
import com.promptguard.entity.PolicyAction;

/**
 * A detection plus the action the policy chose for it.
 * Example: (EMAIL at 5–18, MASK), (CREDIT_CARD at 30–49, BLOCK).
 */
public record EvaluatedDetection(Detection detection, PolicyAction action) {
}

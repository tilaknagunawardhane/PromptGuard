package com.promptguard.dto;

import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.PolicyRule;

import java.time.Instant;

/** JSON for one rule: {@code { "detectorType": "EMAIL", "action": "MASK", "enabled": true, "updatedAt": "..." }} */
public record PolicyRuleResponse(DetectorType detectorType, PolicyAction action, boolean enabled, Instant updatedAt) {

    public static PolicyRuleResponse from(PolicyRule rule) {
        return new PolicyRuleResponse(rule.getDetectorType(), rule.getAction(), rule.isEnabled(), rule.getUpdatedAt());
    }
}

package com.promptguard.dto;

import com.promptguard.entity.AuditLog;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;

import java.math.BigDecimal;
import java.time.Instant;

/** JSON for one audit row. The prompt is the MASKED version, as stored. */
public record AuditLogResponse(
        Long id,
        Long userId,
        String userEmail,
        RequestOutcome outcome,
        PolicyAction decision,
        int detectionCount,
        String maskedPrompt,
        String provider,
        String model,
        Integer promptTokens,
        Integer completionTokens,
        BigDecimal costUsd,
        Long latencyMs,
        String errorMessage,
        Instant createdAt
) {

    /** Needs the user loaded (the repository query JOINs it via @EntityGraph). */
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getUser() == null ? null : log.getUser().getId(),
                log.getUser() == null ? null : log.getUser().getEmail(),
                log.getOutcome(),
                log.getDecision(),
                log.getDetectionCount(),
                log.getMaskedPrompt(),
                log.getProvider(),
                log.getModel(),
                log.getPromptTokens(),
                log.getCompletionTokens(),
                log.getCostUsd(),
                log.getLatencyMs(),
                log.getErrorMessage(),
                log.getCreatedAt());
    }
}

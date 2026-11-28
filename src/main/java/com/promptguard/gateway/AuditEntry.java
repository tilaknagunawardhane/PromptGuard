package com.promptguard.gateway;

import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.gateway.provider.AiResponse;

import java.math.BigDecimal;

/**
 * Everything we want to write to the audit log for one gateway request.
 *
 * <p>Why a record instead of a method with 11 parameters? {@code record(1L, COMPLETED, MASK, "...", 2, ...)}
 * is easy to get wrong (which number is which?). Grouping them into a named object, a
 * "parameter object", makes calls readable and adding a field doesn't break every caller.
 *
 * @param teamId       the user's team at request time (null for users without a team)
 * @param aiResponse   null when the AI was never called (BLOCKED) or failed
 * @param costUsd      null when the price is unknown or there was no AI call
 * @param errorMessage only for FAILED
 */
public record AuditEntry(
        Long userId,
        Long teamId,
        RequestOutcome outcome,
        PolicyAction decision,
        String maskedPrompt,
        int detectionCount,
        String provider,
        String requestedModel,
        AiResponse aiResponse,
        BigDecimal costUsd,
        long latencyMs,
        String errorMessage
) {
}

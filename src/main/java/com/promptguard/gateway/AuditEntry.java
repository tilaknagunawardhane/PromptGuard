package com.promptguard.gateway;

import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.gateway.provider.AiResponse;

import java.math.BigDecimal;

/**
 * Everything we want to write to the audit log for one gateway request.
 *
 * <p>Why a record instead of a method with 14 parameters? {@code record(1L, 2L, COMPLETED, MASK, "...", ...)}
 * is easy to get wrong (which number is which?). Grouping them into a named object, a
 * "parameter object", makes calls readable and adding a field doesn't break every caller.
 *
 * @param teamId             the user's team at request time (null for users without a team)
 * @param provider           which provider answered ("openai", "mock", "cache"...)
 * @param aiResponse         null when the AI was never called (BLOCKED) or failed
 * @param costUsd            null when the price is unknown or there was no AI call
 * @param errorMessage       only for FAILED
 * @param responseRedactions sensitive values removed from the answer
 * @param cacheHit           answered from the cache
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
        String errorMessage,
        int responseRedactions,
        boolean cacheHit
) {

    /** Shortcut for requests that never got an answer (BLOCKED / FAILED). */
    public static AuditEntry withoutAnswer(Long userId, Long teamId, RequestOutcome outcome, PolicyAction decision,
                                           String maskedPrompt, int detectionCount, String provider,
                                           String requestedModel, long latencyMs, String errorMessage) {
        return new AuditEntry(userId, teamId, outcome, decision, maskedPrompt, detectionCount, provider,
                requestedModel, null, null, latencyMs, errorMessage, 0, false);
    }
}

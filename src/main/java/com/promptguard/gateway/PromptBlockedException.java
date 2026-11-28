package com.promptguard.gateway;

import com.promptguard.entity.DetectorType;

import java.util.Set;

/**
 * The policy blocked the request: it was NOT sent to the AI.
 * Turned into an OpenAI-style 400 error by GatewayExceptionHandler.
 *
 * <p>Carries data (not just a message) so the handler can build a detailed response:
 * which types caused the block, and the audit id for follow-up.
 */
public class PromptBlockedException extends RuntimeException {

    private final Set<DetectorType> blockedTypes;
    private final Long auditId;

    public PromptBlockedException(Set<DetectorType> blockedTypes, Long auditId) {
        super("Request blocked by PromptGuard policy: it contains " + blockedTypes
                + ". Remove that data and try again.");
        this.blockedTypes = Set.copyOf(blockedTypes);
        this.auditId = auditId;
    }

    public Set<DetectorType> getBlockedTypes() {
        return blockedTypes;
    }

    public Long getAuditId() {
        return auditId;
    }
}

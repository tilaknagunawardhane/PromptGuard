package com.promptguard.dto;

import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;

import java.time.Instant;

/**
 * Optional filters for audit search. Every field may be null = "don't filter on this".
 * {@code GET /api/v1/audit-logs?userId=4&outcome=BLOCKED&from=2026-11-01&to=2026-11-30}
 *
 * @param from inclusive start (00:00 UTC of the "from" date)
 * @param to   EXCLUSIVE end (00:00 UTC of the day AFTER the "to" date)
 */
public record AuditSearchCriteria(Long userId, Long teamId, RequestOutcome outcome,
                                  PolicyAction decision, Instant from, Instant to) {
}

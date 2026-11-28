package com.promptguard.dto;

import java.math.BigDecimal;

/**
 * One line of a usage report, e.g. for groupBy=TEAM:
 * <pre>{ "key": "Support", "requests": 42, "blockedRequests": 3, "promptTokens": 9100, "completionTokens": 15000, "costUsd": 0.0104 }</pre>
 *
 * <p>Created directly by a JPQL query: {@code select new com.promptguard.dto.UsageRow(...)}.
 * Hibernate calls this constructor once per result row, so the database does the counting and
 * summing (fast) instead of loading every audit row into Java (slow).
 *
 * <p>Boxed types ({@code Long}, not {@code long}) because SQL SUM over no values is NULL.
 * The compact constructor turns those NULLs into zeros.
 *
 * @param key the group: team name, user email or model name
 */
public record UsageRow(String key, Long requests, Long blockedRequests,
                       Long promptTokens, Long completionTokens, BigDecimal costUsd) {

    public UsageRow {
        requests = requests == null ? 0L : requests;
        blockedRequests = blockedRequests == null ? 0L : blockedRequests;
        promptTokens = promptTokens == null ? 0L : promptTokens;
        completionTokens = completionTokens == null ? 0L : completionTokens;
        costUsd = costUsd == null ? BigDecimal.ZERO : costUsd;
    }
}

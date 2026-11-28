package com.promptguard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/v1/usage?groupBy=TEAM&from=2026-11-01&to=2026-11-30}
 *
 * @param teamId set when the report is limited to one team (always for a TEAM_ADMIN)
 * @param totals one extra row adding up all rows (key = "TOTAL")
 */
public record UsageReport(LocalDate from, LocalDate to, UsageGroupBy groupBy, Long teamId,
                          List<UsageRow> rows, UsageRow totals) {

    /** What to group the numbers by. */
    public enum UsageGroupBy { TEAM, USER, MODEL }

    /**
     * Add all rows together with {@code reduce}: start from a zero row, then combine
     * two rows into one, again and again, until one row is left.
     */
    public static UsageRow total(List<UsageRow> rows) {
        return rows.stream().reduce(
                new UsageRow("TOTAL", 0L, 0L, 0L, 0L, BigDecimal.ZERO),        // starting value
                (a, b) -> new UsageRow("TOTAL",
                        a.requests() + b.requests(),
                        a.blockedRequests() + b.blockedRequests(),
                        a.promptTokens() + b.promptTokens(),
                        a.completionTokens() + b.completionTokens(),
                        a.costUsd().add(b.costUsd())));                           // BigDecimal: add(), not +
    }
}

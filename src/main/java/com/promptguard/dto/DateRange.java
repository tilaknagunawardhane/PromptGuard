package com.promptguard.dto;

import com.promptguard.exception.InvalidRequestException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * A date range from API parameters, converted to exact instants in UTC.
 *
 * <pre>
 *   ?from=2026-11-01&amp;to=2026-11-30   (both days INCLUSIVE, as people say it)
 *        ↓
 *   start = 2026-11-01T00:00:00Z   (inclusive)
 *   end   = 2026-12-01T00:00:00Z   (EXCLUSIVE: the start of the day after "to")
 * </pre>
 * Why an exclusive end? {@code createdAt < end} includes every moment of Nov 30th, even
 * 23:59:59.999. With "≤ 2026-11-30T23:59:59" you'd lose the last fraction of a second.
 *
 * @param fromDate as given (or defaulted), for showing in responses
 * @param toDate   as given (or defaulted)
 */
public record DateRange(LocalDate fromDate, LocalDate toDate, Instant start, Instant end) {

    private static final long MAX_DAYS = 366;

    /**
     * @param from may be null → first day of the current month
     * @param to   may be null → today
     * @throws InvalidRequestException if from is after to, or the range is longer than a year
     */
    public static DateRange of(LocalDate from, LocalDate to, Clock clock) {
        LocalDate today = LocalDate.now(clock);
        LocalDate effectiveFrom = from != null ? from : YearMonth.from(today).atDay(1);
        LocalDate effectiveTo = to != null ? to : today;

        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new InvalidRequestException("'from' must be on or before 'to'");
        }
        if (ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) > MAX_DAYS) {
            throw new InvalidRequestException("Date range can be at most " + MAX_DAYS + " days");
        }
        return new DateRange(effectiveFrom, effectiveTo,
                effectiveFrom.atStartOfDay().toInstant(ZoneOffset.UTC),
                effectiveTo.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
    }
}

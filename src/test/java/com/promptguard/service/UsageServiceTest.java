package com.promptguard.service;

import com.promptguard.dto.DateRange;
import com.promptguard.dto.UsageReport;
import com.promptguard.dto.UsageReport.UsageGroupBy;
import com.promptguard.dto.UsageRow;
import com.promptguard.entity.Role;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.repository.AuditLogRepository;
import com.promptguard.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UsageServiceTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T10:00:00Z"), ZoneOffset.UTC);
    private AuditLogRepository repository;
    private UsageService service;

    private final AuthenticatedUser admin = new AuthenticatedUser(1L, "a@x.com", Role.ADMIN, null);
    private final AuthenticatedUser teamAdmin = new AuthenticatedUser(2L, "t@x.com", Role.TEAM_ADMIN, 5L);

    @BeforeEach
    void setUp() {
        repository = mock(AuditLogRepository.class);
        service = new UsageService(repository, clock);
    }

    @Test
    void defaultRangeIsThisMonthAndTotalsAddUp() {
        when(repository.usageByTeam(any(), any(), any())).thenReturn(List.of(
                new UsageRow("Support", 10L, 1L, 100L, 200L, new BigDecimal("0.50")),
                new UsageRow("Sales", 5L, 0L, 50L, 70L, new BigDecimal("0.25"))));

        UsageReport report = service.report(UsageGroupBy.TEAM, null, null, null, admin);

        assertThat(report.from()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(report.to()).isEqualTo(LocalDate.of(2026, 11, 28));
        assertThat(report.totals().requests()).isEqualTo(15L);
        assertThat(report.totals().costUsd()).isEqualByComparingTo("0.75");
    }

    @Test
    void teamAdminAlwaysSeesOnlyOwnTeam() {
        service.report(UsageGroupBy.USER, null, null, 999L, teamAdmin);   // asks for team 999...

        verify(repository).usageByUser(any(), any(), eq(5L));            // ...but gets their own team 5
    }

    @Test
    void adminCanFilterByAnyTeam() {
        service.report(UsageGroupBy.MODEL, null, null, 3L, admin);

        verify(repository).usageByModel(any(), any(), eq(3L));
    }

    @Test
    void dateRangeEndIsExclusiveStartOfNextDay() {
        DateRange range = DateRange.of(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), clock);

        assertThat(range.start()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(range.end()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void invalidRangesAreRejected() {
        assertThatThrownBy(() -> DateRange.of(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1), clock))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> DateRange.of(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 1, 1), clock))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void nullSumsBecomeZero() {
        UsageRow row = new UsageRow("x", 3L, null, null, null, null);

        assertThat(row.promptTokens()).isZero();
        assertThat(row.costUsd()).isEqualByComparingTo("0");
    }
}

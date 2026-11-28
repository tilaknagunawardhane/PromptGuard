package com.promptguard.limits;

import com.promptguard.dto.BudgetStatus;
import com.promptguard.entity.Role;
import com.promptguard.entity.Team;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.AuditLogRepository;
import com.promptguard.repository.TeamRepository;
import com.promptguard.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BudgetServiceTest {

    // "Now" is frozen at 30 Nov 2026, 23:59 UTC: Clock.fixed makes time predictable in tests.
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-30T23:59:00Z"), ZoneOffset.UTC);
    private static final Instant NOV_1 = Instant.parse("2026-11-01T00:00:00Z");

    private TeamRepository teamRepository;
    private AuditLogRepository auditLogRepository;
    private BudgetService service;

    @BeforeEach
    void setUp() {
        teamRepository = mock(TeamRepository.class);
        auditLogRepository = mock(AuditLogRepository.class);
        service = new BudgetService(teamRepository, auditLogRepository, clock);
    }

    private void team(long id, String budget, String spent) {
        when(teamRepository.findById(id)).thenReturn(Optional.of(new Team("Support", new BigDecimal(budget))));
        when(auditLogRepository.sumCostForTeamSince(eq(id), any()))
                .thenReturn(spent == null ? null : new BigDecimal(spent));
    }

    @Test
    void periodStartsOnTheFirstOfTheMonthUtc() {
        assertThat(service.monthStart()).isEqualTo(NOV_1);
    }

    @Test
    void underBudgetIsAllowed() {
        team(2, "100", "99.99");
        service.checkCanSpend(2L);   // no exception
    }

    @Test
    void atOrOverBudgetIsRefused() {
        team(2, "100", "100.00");   // exactly at budget counts as spent (compareTo >= 0)
        assertThatThrownBy(() -> service.checkCanSpend(2L))
                .isInstanceOf(BudgetExceededException.class)
                .hasMessageContaining("Support")
                .hasMessageContaining("$100.00 of $100.00");   // money shown as dollars and cents
    }

    @Test
    void zeroBudgetMeansUnlimited() {
        team(2, "0", "5000");
        service.checkCanSpend(2L);   // no exception
    }

    @Test
    void usersWithoutTeamAreNotChecked() {
        service.checkCanSpend(null);
        verifyNoInteractions(teamRepository, auditLogRepository);
    }

    @Test
    void noSpendingYetCountsAsZero() {
        team(2, "100", null);   // SQL SUM over no rows = NULL
        service.checkCanSpend(2L);
    }

    @Test
    void statusShowsRemainingAndPercent() {
        team(2, "200", "50");

        BudgetStatus status = service.status(2L, new AuthenticatedUser(1L, "a@x.com", Role.ADMIN, null));

        assertThat(status.remainingUsd()).isEqualByComparingTo("150");
        assertThat(status.percentUsed()).isEqualByComparingTo("25.00");
        assertThat(status.periodStart()).isEqualTo(NOV_1);
    }

    @Test
    void teamAdminCannotSeeAnotherTeamsBudget() {
        AuthenticatedUser otherTeamAdmin = new AuthenticatedUser(5L, "ta@x.com", Role.TEAM_ADMIN, 9L);

        assertThatThrownBy(() -> service.status(2L, otherTeamAdmin))
                .isInstanceOf(ResourceNotFoundException.class);   // 404 hides that team 2 exists
    }
}

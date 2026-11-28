package com.promptguard.limits;

import com.promptguard.dto.BudgetStatus;
import com.promptguard.entity.Role;
import com.promptguard.entity.Team;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.AuditLogRepository;
import com.promptguard.repository.TeamRepository;
import com.promptguard.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

/**
 * Monthly AI budgets per team.
 *
 * <p>Rules:
 * <ul>
 *   <li>The period is the current CALENDAR MONTH in UTC (1st, 00:00 → now).</li>
 *   <li>A budget of {@code 0} means "unlimited".</li>
 *   <li>Users without a team (admins, compliance officers) have no budget.</li>
 *   <li>Only COMPLETED requests cost money (blocked/failed ones have no cost).</li>
 * </ul>
 *
 * <p><b>Soft limit, honestly:</b> we check money spent SO FAR before calling the AI. We can't know
 * the cost of a request before it runs, and 5 requests arriving at the same moment all pass the
 * check together. So a team can overshoot by a few requests' worth. Making it exact would need
 * reserving money before each call and locking. That's a deliberate trade-off: simple and fast,
 * slightly over budget at worst.
 */
@Service
public class BudgetService {

    private final TeamRepository teamRepository;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    public BudgetService(TeamRepository teamRepository, AuditLogRepository auditLogRepository, Clock clock) {
        this.teamRepository = teamRepository;
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    /**
     * Called by the gateway before every AI call.
     *
     * @throws BudgetExceededException when the team has spent its budget this month
     */
    @Transactional(readOnly = true)
    public void checkCanSpend(Long teamId) {
        if (teamId == null) {
            return;   // no team → no budget
        }
        Team team = teamRepository.findById(teamId).orElse(null);
        if (team == null || isUnlimited(team)) {
            return;
        }
        BigDecimal spent = spentThisMonth(teamId);
        // compareTo, NOT equals: for BigDecimal, equals() also compares scale, so 5.0 ≠ 5.00!
        if (spent.compareTo(team.getMonthlyBudgetUsd()) >= 0) {
            throw new BudgetExceededException(team.getName(), team.getMonthlyBudgetUsd(), spent);
        }
    }

    /**
     * Budget status for the dashboard. A TEAM_ADMIN may only see their own team.
     * For other teams we answer 404, not 403: that doesn't even reveal the team exists.
     */
    @Transactional(readOnly = true)
    public BudgetStatus status(Long teamId, AuthenticatedUser viewer) {
        if (viewer.role() == Role.TEAM_ADMIN && !teamId.equals(viewer.teamId())) {
            throw new ResourceNotFoundException("Team", teamId);
        }
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("Team", teamId));

        BigDecimal spent = spentThisMonth(teamId);
        if (isUnlimited(team)) {
            return new BudgetStatus(team.getId(), team.getName(), true, team.getMonthlyBudgetUsd(),
                    spent, null, null, monthStart());
        }
        BigDecimal budget = team.getMonthlyBudgetUsd();
        BigDecimal remaining = budget.subtract(spent).max(BigDecimal.ZERO);   // never negative
        BigDecimal percent = spent.multiply(BigDecimal.valueOf(100)).divide(budget, 2, RoundingMode.HALF_UP);
        return new BudgetStatus(team.getId(), team.getName(), false, budget, spent, remaining, percent, monthStart());
    }

    BigDecimal spentThisMonth(Long teamId) {
        BigDecimal sum = auditLogRepository.sumCostForTeamSince(teamId, monthStart());
        return sum == null ? BigDecimal.ZERO : sum;   // SUM of no rows is NULL in SQL
    }

    /** The 1st of the current month at 00:00 UTC, based on the injected clock. */
    Instant monthStart() {
        return YearMonth.now(clock).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private static boolean isUnlimited(Team team) {
        return team.getMonthlyBudgetUsd().signum() <= 0;   // signum: -1, 0 or 1
    }
}

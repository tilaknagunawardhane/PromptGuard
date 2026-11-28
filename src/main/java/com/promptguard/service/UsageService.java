package com.promptguard.service;

import com.promptguard.dto.DateRange;
import com.promptguard.dto.UsageReport;
import com.promptguard.dto.UsageReport.UsageGroupBy;
import com.promptguard.dto.UsageRow;
import com.promptguard.entity.Role;
import com.promptguard.repository.AuditLogRepository;
import com.promptguard.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Usage and spending reports, grouped by team, user or model.
 *
 * <p><b>Data-level authorization:</b> SecurityConfig decides WHO may call /usage
 * (TEAM_ADMIN, COMPLIANCE_OFFICER, ADMIN). This service decides WHICH DATA they see:
 * a TEAM_ADMIN always gets their own team's numbers, whatever teamId they ask for.
 * URL rules alone can't express "only your own rows".
 */
@Service
public class UsageService {

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    public UsageService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UsageReport report(UsageGroupBy groupBy, LocalDate from, LocalDate to, Long teamId,
                              AuthenticatedUser viewer) {
        DateRange range = DateRange.of(from, to, clock);

        Long effectiveTeamId = viewer.role() == Role.TEAM_ADMIN ? viewer.teamId() : teamId;

        // Switch expression on an enum: one repository query per grouping.
        List<UsageRow> rows = switch (groupBy) {
            case TEAM -> auditLogRepository.usageByTeam(range.start(), range.end(), effectiveTeamId);
            case USER -> auditLogRepository.usageByUser(range.start(), range.end(), effectiveTeamId);
            case MODEL -> auditLogRepository.usageByModel(range.start(), range.end(), effectiveTeamId);
        };

        return new UsageReport(range.fromDate(), range.toDate(), groupBy, effectiveTeamId,
                rows, UsageReport.total(rows));
    }
}

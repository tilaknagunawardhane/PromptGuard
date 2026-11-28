package com.promptguard.controller;

import com.promptguard.dto.UsageReport;
import com.promptguard.dto.UsageReport.UsageGroupBy;
import com.promptguard.security.AuthenticatedUser;
import com.promptguard.service.UsageService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * {@code GET /api/v1/usage?groupBy=TEAM|USER|MODEL&from=2026-11-01&to=2026-11-30&teamId=2}
 * All parameters are optional: default = this month, grouped by team.
 * TEAM_ADMIN, COMPLIANCE_OFFICER, ADMIN (a TEAM_ADMIN only ever sees their own team).
 */
@RestController
@RequestMapping("/api/v1/usage")
public class UsageController {

    private final UsageService usageService;

    public UsageController(UsageService usageService) {
        this.usageService = usageService;
    }

    /**
     * {@code @DateTimeFormat(iso = DATE)}: parse "2026-11-01" into a LocalDate.
     * A bad date ("2026-13-45") → MethodArgumentTypeMismatchException → 400.
     */
    @GetMapping
    public UsageReport usage(@RequestParam(defaultValue = "TEAM") UsageGroupBy groupBy,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) Long teamId,
                             @AuthenticationPrincipal AuthenticatedUser me) {
        return usageService.report(groupBy, from, to, teamId, me);
    }
}

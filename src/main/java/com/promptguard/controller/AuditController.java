package com.promptguard.controller;

import com.promptguard.dto.AuditLogResponse;
import com.promptguard.dto.AuditSearchCriteria;
import com.promptguard.dto.PageResponse;
import com.promptguard.entity.PolicyAction;
import com.promptguard.entity.RequestOutcome;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.gateway.AuditService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Audit log search. COMPLIANCE_OFFICER and ADMIN only (SecurityConfig).
 * <pre>
 *   GET /api/v1/audit-logs
 *       ?userId=4 &amp;teamId=2 &amp;outcome=BLOCKED &amp;decision=MASK
 *       &amp;from=2026-11-01 &amp;to=2026-11-30 &amp;page=0 &amp;size=20
 * </pre>
 * Every filter is optional; newest entries first.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public PageResponse<AuditLogResponse> search(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) RequestOutcome outcome,
            @RequestParam(required = false) PolicyAction decision,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRequestException("'from' must be on or before 'to'");
        }
        AuditSearchCriteria criteria = new AuditSearchCriteria(userId, teamId, outcome, decision,
                from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC),
                to == null ? null : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));   // exclusive end
        return auditService.search(criteria, page, size);
    }
}

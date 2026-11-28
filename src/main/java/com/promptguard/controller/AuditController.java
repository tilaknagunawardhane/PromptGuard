package com.promptguard.controller;

import com.promptguard.dto.AuditLogResponse;
import com.promptguard.dto.PageResponse;
import com.promptguard.gateway.AuditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/audit-logs?page=0&size=20}: newest audit entries first.
 * COMPLIANCE_OFFICER and ADMIN only (SecurityConfig). Filtering by user/date comes in Phase 4.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    /**
     * {@code @RequestParam}: reads {@code ?page=...&size=...} from the URL.
     * {@code defaultValue} is used when the parameter is missing.
     */
    @GetMapping
    public PageResponse<AuditLogResponse> recent(@RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return auditService.recent(page, size);
    }
}

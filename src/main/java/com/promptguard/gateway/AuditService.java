package com.promptguard.gateway;

import com.promptguard.dto.AuditLogResponse;
import com.promptguard.dto.AuditSearchCriteria;
import com.promptguard.dto.PageResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.AuditLog;
import com.promptguard.entity.Team;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.repository.AuditLogRepository;
import com.promptguard.repository.AuditLogSpecifications;
import com.promptguard.repository.TeamRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and reads the audit trail.
 *
 * <p>{@link #record} has its OWN transaction. GatewayService deliberately has none, so a failed
 * or blocked request (which ends with an exception) can't roll back its audit row. Blocked
 * requests are exactly the ones a compliance officer most wants to see.
 */
@Service
public class AuditService {

    /** Audit rows store at most this many characters of the masked prompt. */
    static final int MAX_STORED_PROMPT = 20_000;
    private static final int MAX_PAGE_SIZE = 100;

    private final AuditLogRepository auditLogRepository;
    private final AppUserRepository userRepository;
    private final TeamRepository teamRepository;

    public AuditService(AuditLogRepository auditLogRepository, AppUserRepository userRepository,
                        TeamRepository teamRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
    }

    /** @return the new audit log id (returned to the client in a header, for support/debugging) */
    @Transactional
    public Long record(AuditEntry entry) {
        // getReferenceById: a lightweight "proxy" holding only the id. No SELECT is run.
        // Enough to fill a foreign key. (findById would load the whole row for nothing.)
        AppUser user = userRepository.getReferenceById(entry.userId());
        Team team = entry.teamId() == null ? null : teamRepository.getReferenceById(entry.teamId());

        AuditLog log = new AuditLog(user, team, entry.outcome(), entry.decision(),
                truncate(entry.maskedPrompt()), entry.detectionCount());

        if (entry.aiResponse() != null) {
            log.recordAiCall(entry.provider(), entry.aiResponse().model(),
                    entry.aiResponse().promptTokens(), entry.aiResponse().completionTokens(),
                    entry.costUsd(), entry.latencyMs());
        } else {
            log.recordAiCall(entry.provider(), entry.requestedModel(), null, null, null, entry.latencyMs());
        }
        log.recordError(entry.errorMessage());
        log.recordResponse(entry.responseRedactions(), entry.cacheHit());

        return auditLogRepository.save(log).getId();
    }

    /**
     * Search with optional filters, newest first, one page at a time.
     * Each filter that is set adds one WHERE condition; unset filters are simply left out.
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(AuditSearchCriteria criteria, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);   // clamp to 1..100
        int safePage = Math.max(page, 0);
        PageRequest pageRequest = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        var result = auditLogRepository.findAll(AuditLogSpecifications.matching(criteria), pageRequest);
        return PageResponse.from(result.map(AuditLogResponse::from));
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_STORED_PROMPT) {
            return text;
        }
        return text.substring(0, MAX_STORED_PROMPT) + "...[truncated]";
    }
}

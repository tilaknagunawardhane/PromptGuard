package com.promptguard.gateway;

import com.promptguard.dto.AuditLogResponse;
import com.promptguard.dto.PageResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.AuditLog;
import com.promptguard.repository.AppUserRepository;
import com.promptguard.repository.AuditLogRepository;
import org.springframework.data.domain.PageRequest;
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

    public AuditService(AuditLogRepository auditLogRepository, AppUserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    /** @return the new audit log id (returned to the client in a header, for support/debugging) */
    @Transactional
    public Long record(AuditEntry entry) {
        // getReferenceById: a lightweight "proxy" holding only the id. No SELECT is run.
        // Enough to fill the user_id foreign key. (findById would load the whole row for nothing.)
        AppUser user = userRepository.getReferenceById(entry.userId());

        AuditLog log = new AuditLog(user, entry.outcome(), entry.decision(),
                truncate(entry.maskedPrompt()), entry.detectionCount());

        if (entry.aiResponse() != null) {
            log.recordAiCall(entry.provider(), entry.aiResponse().model(),
                    entry.aiResponse().promptTokens(), entry.aiResponse().completionTokens(),
                    entry.costUsd(), entry.latencyMs());
        } else {
            log.recordAiCall(entry.provider(), entry.requestedModel(), null, null, null, entry.latencyMs());
        }
        log.recordError(entry.errorMessage());

        return auditLogRepository.save(log).getId();
    }

    /** Newest first, one page at a time. */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> recent(int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);   // clamp to 1..100
        int safePage = Math.max(page, 0);
        var result = auditLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(safePage, safeSize));
        return PageResponse.from(result.map(AuditLogResponse::from));
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_STORED_PROMPT) {
            return text;
        }
        return text.substring(0, MAX_STORED_PROMPT) + "...[truncated]";
    }
}

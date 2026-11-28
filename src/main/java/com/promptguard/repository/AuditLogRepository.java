package com.promptguard.repository;

import com.promptguard.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Database access for {@link AuditLog}. Used from Phase 3. */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * Page/Pageable = pagination: return results 20 at a time instead of
     * loading millions of rows into memory (Phase 4).
     */
    Page<AuditLog> findByUser_IdOrderByCreatedAtDesc(Long userId, Pageable pageable);
}

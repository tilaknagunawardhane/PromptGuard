package com.promptguard.repository;

import com.promptguard.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Database access for {@link AuditLog}. */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * Page/Pageable = pagination: return results 20 at a time instead of loading
     * millions of rows into memory.
     */
    Page<AuditLog> findByUser_IdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /**
     * Newest first. {@code @EntityGraph("user")} JOINs the user in the same query, so showing
     * each row's email doesn't cost one extra query per row (the N+1 problem again).
     */
    @EntityGraph(attributePaths = "user")
    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
}

package com.promptguard.repository;

import com.promptguard.dto.UsageRow;
import com.promptguard.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Database access for {@link AuditLog}.
 *
 * <p>{@code JpaSpecificationExecutor} adds {@code findAll(Specification, Pageable)}: queries
 * built from optional filters at runtime (see AuditLogSpecifications).
 *
 * <p>{@code @Query} methods use JPQL: SQL-like, but written against ENTITY and FIELD names
 * ({@code AuditLog a}, {@code a.costUsd}), not table/column names. Hibernate translates it
 * to SQL and checks it at startup, so a typo fails immediately, not in production.
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    /**
     * Search with optional filters, newest first. We override the inherited method only to add
     * {@code @EntityGraph}, so user and team are JOINed (no N+1 queries for emails/team names).
     */
    @Override
    @EntityGraph(attributePaths = {"user", "team"})
    Page<AuditLog> findAll(Specification<AuditLog> spec, Pageable pageable);

    /** Money spent by a team since a moment (start of month). NULL when there are no rows. */
    @Query("""
            select sum(a.costUsd) from AuditLog a
            where a.team.id = :teamId and a.createdAt >= :since
            """)
    BigDecimal sumCostForTeamSince(@Param("teamId") Long teamId, @Param("since") Instant since);

    // ---------------- usage reports: GROUP BY in the database ----------------
    // "(:teamId is null or ...)" = optional filter: when teamId is null, the condition is ignored.
    // "case when ... then 1 else 0 end" summed = count of rows matching a condition.

    @Query("""
            select new com.promptguard.dto.UsageRow(
                coalesce(t.name, '(no team)'),
                count(a),
                sum(case when a.outcome = com.promptguard.entity.RequestOutcome.BLOCKED then 1L else 0L end),
                sum(a.promptTokens), sum(a.completionTokens), sum(a.costUsd))
            from AuditLog a left join a.team t
            where a.createdAt >= :from and a.createdAt < :to
              and (:teamId is null or t.id = :teamId)
            group by t.name
            order by sum(a.costUsd) desc nulls last
            """)
    List<UsageRow> usageByTeam(@Param("from") Instant from, @Param("to") Instant to, @Param("teamId") Long teamId);

    @Query("""
            select new com.promptguard.dto.UsageRow(
                u.email,
                count(a),
                sum(case when a.outcome = com.promptguard.entity.RequestOutcome.BLOCKED then 1L else 0L end),
                sum(a.promptTokens), sum(a.completionTokens), sum(a.costUsd))
            from AuditLog a join a.user u left join a.team t
            where a.createdAt >= :from and a.createdAt < :to
              and (:teamId is null or t.id = :teamId)
            group by u.email
            order by sum(a.costUsd) desc nulls last
            """)
    List<UsageRow> usageByUser(@Param("from") Instant from, @Param("to") Instant to, @Param("teamId") Long teamId);

    @Query("""
            select new com.promptguard.dto.UsageRow(
                coalesce(a.model, '(unknown)'),
                count(a),
                sum(case when a.outcome = com.promptguard.entity.RequestOutcome.BLOCKED then 1L else 0L end),
                sum(a.promptTokens), sum(a.completionTokens), sum(a.costUsd))
            from AuditLog a left join a.team t
            where a.createdAt >= :from and a.createdAt < :to
              and (:teamId is null or t.id = :teamId)
            group by a.model
            order by sum(a.costUsd) desc nulls last
            """)
    List<UsageRow> usageByModel(@Param("from") Instant from, @Param("to") Instant to, @Param("teamId") Long teamId);
}

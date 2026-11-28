package com.promptguard.repository;

import com.promptguard.dto.AuditSearchCriteria;
import com.promptguard.entity.AuditLog;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a DYNAMIC query from optional filters.
 *
 * <p>The problem: 6 optional filters = 2⁶ = 64 combinations. Writing a repository method for each
 * ({@code findByUserIdAndOutcome}, {@code findByOutcomeAndCreatedAtAfter}, ...) is impossible.
 *
 * <p>The solution: a {@link Specification} is ONE condition ("user id = 4"), written as a lambda
 * {@code (root, query, cb) -> cb.equal(root.get("user").get("id"), 4)}:
 * <ul>
 *   <li>{@code root}: the entity being queried (AuditLog), used to reach its fields</li>
 *   <li>{@code cb}: the CriteriaBuilder, a factory for conditions (equal, greaterThan, and...)</li>
 * </ul>
 * We add one Specification per filter that is SET, then combine them with AND.
 *
 * <p>A "utility class": only static methods, so the private constructor prevents creating instances.
 */
public final class AuditLogSpecifications {

    private AuditLogSpecifications() {
    }

    public static Specification<AuditLog> matching(AuditSearchCriteria c) {
        List<Specification<AuditLog>> specs = new ArrayList<>();

        if (c.userId() != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("user").get("id"), c.userId()));
        }
        if (c.teamId() != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("team").get("id"), c.teamId()));
        }
        if (c.outcome() != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("outcome"), c.outcome()));
        }
        if (c.decision() != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("decision"), c.decision()));
        }
        if (c.from() != null) {
            specs.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), c.from()));
        }
        if (c.to() != null) {
            specs.add((root, query, cb) -> cb.lessThan(root.get("createdAt"), c.to()));
        }

        // allOf = AND of every condition. With an empty list it matches everything.
        return Specification.allOf(specs);
    }
}

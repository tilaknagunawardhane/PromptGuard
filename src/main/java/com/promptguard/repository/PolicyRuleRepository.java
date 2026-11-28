package com.promptguard.repository;

import com.promptguard.entity.DetectorType;
import com.promptguard.entity.PolicyRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Database access for {@link PolicyRule}. Used from Phase 2. */
@Repository
public interface PolicyRuleRepository extends JpaRepository<PolicyRule, Long> {

    Optional<PolicyRule> findByDetectorType(DetectorType detectorType);

    List<PolicyRule> findByEnabledTrue();
}

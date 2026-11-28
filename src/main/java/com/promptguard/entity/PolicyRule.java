package com.promptguard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * "When you find data of type X, do action Y." Maps to {@code policy_rules}.
 * Example rows: EMAIL → MASK, CREDIT_CARD → BLOCK.
 * The default rules are inserted by the V1 migration.
 */
@Entity
@Table(name = "policy_rules")
public class PolicyRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "detector_type", nullable = false, unique = true, length = 30)
    private DetectorType detectorType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PolicyAction action;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PolicyRule() {
    }

    public PolicyRule(DetectorType detectorType, PolicyAction action) {
        this.detectorType = detectorType;
        this.action = action;
    }

    /** Runs before INSERT and before every UPDATE, so updatedAt is always current. */
    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public DetectorType getDetectorType() {
        return detectorType;
    }

    public PolicyAction getAction() {
        return action;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setAction(PolicyAction action) {
        this.action = action;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}

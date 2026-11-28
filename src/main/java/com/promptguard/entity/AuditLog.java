package com.promptguard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One record per request that passed through the gateway. Maps to {@code audit_logs}.
 *
 * <p>Audit logs are write-once: there are no setters for most fields after creation.
 * An audit trail that can be edited isn't trustworthy.
 *
 * <p>IMPORTANT: we store the MASKED prompt only. If this table ever leaked,
 * it must not leak the sensitive data we promised to protect.
 */
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    /**
     * The team the user belonged to WHEN the request was made (added in V3).
     * A snapshot: if the user changes team later, past spending stays with the old team.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    private Team team;

    /** The overall result for this request. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PolicyAction decision;

    /** columnDefinition = "TEXT": unlimited length (a String defaults to VARCHAR(255)). */
    @Column(name = "masked_prompt", columnDefinition = "TEXT")
    private String maskedPrompt;

    @Column(name = "detection_count", nullable = false)
    private int detectionCount;

    @Column(length = 50)
    private String provider;

    @Column(length = 100)
    private String model;

    // Integer/Long (boxed) instead of int/long: these can be null,
    // e.g. a BLOCKED request never reached the AI, so it has no token counts.
    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "cost_usd", precision = 12, scale = 6)
    private BigDecimal costUsd;

    @Column(name = "latency_ms")
    private Long latencyMs;

    /** Added in migration V2. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestOutcome outcome;

    /** Added in migration V2. Technical reason for FAILED, never prompt content. */
    @Column(name = "error_message", length = 500)
    private String errorMessage;

    /** Added in V4: sensitive values removed from the AI's answer. */
    @Column(name = "response_redactions", nullable = false)
    private int responseRedactions;

    /** Added in V4: answered from the cache (no AI call, no cost). */
    @Column(name = "cache_hit", nullable = false)
    private boolean cacheHit;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLog() {
    }

    public AuditLog(AppUser user, Team team, RequestOutcome outcome, PolicyAction decision,
                    String maskedPrompt, int detectionCount) {
        this.user = user;
        this.team = team;
        this.outcome = outcome;
        this.decision = decision;
        this.maskedPrompt = maskedPrompt;
        this.detectionCount = detectionCount;
    }

    /** Response-side facts (Phase 5). */
    public void recordResponse(int responseRedactions, boolean cacheHit) {
        this.responseRedactions = responseRedactions;
        this.cacheHit = cacheHit;
    }

    /** For FAILED requests. Cut to the column size so a long message can't break the insert. */
    public void recordError(String message) {
        this.errorMessage = message == null || message.length() <= 500 ? message : message.substring(0, 500);
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    /**
     * Fill in the AI call details after the provider answers (Phase 3).
     * One method instead of five setters keeps related data together.
     */
    public void recordAiCall(String provider, String model, Integer promptTokens,
                             Integer completionTokens, BigDecimal costUsd, Long latencyMs) {
        this.provider = provider;
        this.model = model;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.costUsd = costUsd;
        this.latencyMs = latencyMs;
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public Team getTeam() {
        return team;
    }

    public PolicyAction getDecision() {
        return decision;
    }

    public String getMaskedPrompt() {
        return maskedPrompt;
    }

    public int getDetectionCount() {
        return detectionCount;
    }

    public String getProvider() {
        return provider;
    }

    public String getModel() {
        return model;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public BigDecimal getCostUsd() {
        return costUsd;
    }

    public Long getLatencyMs() {
        return latencyMs;
    }

    public RequestOutcome getOutcome() {
        return outcome;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public int getResponseRedactions() {
        return responseRedactions;
    }

    public boolean isCacheHit() {
        return cacheHit;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

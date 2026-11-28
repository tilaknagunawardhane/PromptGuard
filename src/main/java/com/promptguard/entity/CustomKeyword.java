package com.promptguard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A company-specific sensitive word, e.g. a secret project name or a client's name.
 * Found by KeywordDetector and handled by the CUSTOM_KEYWORD policy rule.
 * Created in migration V3.
 */
@Entity
@Table(name = "custom_keywords")
public class CustomKeyword {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String keyword;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CustomKeyword() {
    }

    public CustomKeyword(String keyword) {
        this.keyword = keyword;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getKeyword() {
        return keyword;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

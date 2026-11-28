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

import java.time.Instant;

/**
 * A person who uses the gateway. Maps to {@code app_users}.
 *
 * <p>Why "AppUser" and not "User"? {@code user} is a reserved word in PostgreSQL
 * and the name clashes with Spring Security's {@code User} class (Phase 2).
 */
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    /** BCrypt hash of the password (Phase 2). Never the real password. */
    @Column(name = "password_hash")
    private String passwordHash;

    /** Hash of the user's gateway API key (Phase 2). */
    @Column(name = "api_key_hash", unique = true)
    private String apiKeyHash;

    /**
     * EnumType.STRING stores "EMPLOYEE" in the column.
     * The default (ORDINAL) would store 0,1,2... which silently breaks if someone
     * reorders the enum values.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Role role;

    /**
     * Relationship: MANY users belong to ONE team.
     * {@code @JoinColumn} = the foreign key column {@code team_id} in this table.
     * {@code LAZY} = don't load the Team from the DB until someone calls getTeam()
     * (saves a query when we don't need it).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "team_id")
    private Team team;

    @Column(nullable = false)
    private boolean active = true;   // primitive boolean: never null, default true

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AppUser() {
    }

    public AppUser(String email, String fullName, Role role, Team team) {
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.team = team;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getApiKeyHash() {
        return apiKeyHash;
    }

    public Role getRole() {
        return role;
    }

    public Team getTeam() {
        return team;
    }

    public boolean isActive() {     // boolean getters are named isX(), not getX()
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setApiKeyHash(String apiKeyHash) {
        this.apiKeyHash = apiKeyHash;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public void setTeam(Team team) {
        this.team = team;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}

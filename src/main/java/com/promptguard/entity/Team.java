package com.promptguard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A department (Engineering, Sales...). Maps to the {@code teams} table.
 *
 * <p>An <b>entity</b> is a Java class where each object = one row in a table.
 * Hibernate reads the annotations to know which table/column each field belongs to.
 */
@Entity                      // "this class is stored in the database"
@Table(name = "teams")       // ...in the table called "teams"
public class Team {

    @Id                                                   // primary key
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // the DB generates it (BIGSERIAL)
    private Long id;            // Long (not long) so it can be null before the row is saved

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    // BigDecimal = exact decimal number. Never use double for money.
    @Column(name = "monthly_budget_usd", nullable = false, precision = 12, scale = 4)
    private BigDecimal monthlyBudgetUsd;

    // Instant = a moment in time in UTC (matches TIMESTAMPTZ in PostgreSQL).
    // updatable = false: once set, Hibernate never changes it.
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * JPA REQUIRES a no-argument constructor: Hibernate creates an empty object
     * and then fills the fields from the database row.
     * {@code protected} so our own code can't accidentally create an empty Team.
     */
    protected Team() {
    }

    /** The constructor OUR code uses to create a new team. */
    public Team(String name, BigDecimal monthlyBudgetUsd) {
        this.name = name;
        this.monthlyBudgetUsd = monthlyBudgetUsd;
    }

    /**
     * Lifecycle callback: Hibernate calls this automatically right before the INSERT.
     * We set the creation time here so no caller can forget to.
     */
    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    // ----- Getters: read access for other classes -----
    // There is no setId() or setCreatedAt(): those are controlled by the DB / onCreate().

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getMonthlyBudgetUsd() {
        return monthlyBudgetUsd;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    // ----- Setters: only for fields that are allowed to change -----

    public void setName(String name) {
        this.name = name;
    }

    public void setMonthlyBudgetUsd(BigDecimal monthlyBudgetUsd) {
        this.monthlyBudgetUsd = monthlyBudgetUsd;
    }
}

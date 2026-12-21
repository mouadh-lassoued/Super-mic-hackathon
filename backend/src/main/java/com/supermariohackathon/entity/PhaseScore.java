package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "phase_scores")
@IdClass(PhaseScoreId.class)
public class PhaseScore {

    @Id
    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Id
    @Column(name = "phase_code", nullable = false, length = 20)
    private String phaseCode;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal score;

    @Column(name = "entered_by_admin_id", nullable = false)
    private UUID enteredByAdminId;

    @Column(name = "updated_by_admin_id", nullable = false)
    private UUID updatedByAdminId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PhaseScore() {
    }

    public PhaseScore(UUID teamId, PhaseCode phaseCode, BigDecimal score, UUID adminId) {
        this.teamId = teamId;
        this.phaseCode = phaseCode.name();
        this.score = score;
        this.enteredByAdminId = adminId;
        this.updatedByAdminId = adminId;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getTeamId() {
        return teamId;
    }

    public String getPhaseCode() {
        return phaseCode;
    }

    public BigDecimal getScore() {
        return score;
    }

    public UUID getEnteredByAdminId() {
        return enteredByAdminId;
    }

    public UUID getUpdatedByAdminId() {
        return updatedByAdminId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void update(BigDecimal score, UUID adminId) {
        this.score = score;
        this.updatedByAdminId = adminId;
    }
}

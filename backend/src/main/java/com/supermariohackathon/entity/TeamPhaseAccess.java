package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "team_phase_access")
@IdClass(TeamPhaseAccessId.class)
public class TeamPhaseAccess {

    @Id
    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Id
    @Column(name = "phase_code", nullable = false, length = 20)
    private String phaseCode;

    @Column(name = "is_unlocked", nullable = false)
    private boolean unlocked;

    @Column(name = "unlocked_at")
    private Instant unlockedAt;

    @Column(name = "updated_by_admin_id")
    private UUID updatedByAdminId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TeamPhaseAccess() {
    }

    public TeamPhaseAccess(UUID teamId, PhaseCode phaseCode) {
        this.teamId = teamId;
        this.phaseCode = phaseCode.name();
        this.unlocked = false;
        this.updatedAt = Instant.now();
    }

    public UUID getTeamId() {
        return teamId;
    }

    public String getPhaseCode() {
        return phaseCode;
    }

    public boolean isUnlocked() {
        return unlocked;
    }

    public Instant getUnlockedAt() {
        return unlockedAt;
    }

    public UUID getUpdatedByAdminId() {
        return updatedByAdminId;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUnlocked(boolean unlocked, UUID adminId, Instant now) {
        this.unlocked = unlocked;
        this.unlockedAt = unlocked ? now : null;
        this.updatedByAdminId = adminId;
        this.updatedAt = now;
    }
}

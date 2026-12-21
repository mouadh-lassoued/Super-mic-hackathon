package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "submissions")
public class Submission {

    @Id
    private UUID id;

    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "phase_code", nullable = false, length = 20)
    private String phaseCode;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubmissionStatus status;

    @Column(name = "submitted_by_session_id")
    private UUID submittedBySessionId;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Submission() {
    }

    public Submission(UUID teamId, PhaseCode phaseCode, int versionNumber, UUID submittedBySessionId) {
        this.id = UUID.randomUUID();
        this.teamId = teamId;
        this.phaseCode = phaseCode.name();
        this.versionNumber = versionNumber;
        this.status = SubmissionStatus.PENDING_REVIEW;
        this.submittedBySessionId = submittedBySessionId;
        this.submittedAt = Instant.now();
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

    public UUID getId() {
        return id;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public String getPhaseCode() {
        return phaseCode;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public SubmissionStatus getStatus() {
        return status;
    }

    public UUID getSubmittedBySessionId() {
        return submittedBySessionId;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void markReviewed(SubmissionStatus status) {
        this.status = status;
    }
}

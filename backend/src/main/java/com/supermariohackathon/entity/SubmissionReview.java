package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "submission_reviews")
public class SubmissionReview {

    @Id
    private UUID id;

    @Column(name = "submission_id", nullable = false, unique = true)
    private UUID submissionId;

    @Column(name = "reviewed_by_admin_id", nullable = false)
    private UUID reviewedByAdminId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReviewDecision decision;

    @Column(name = "rejection_note", columnDefinition = "text")
    private String rejectionNote;

    @Column(name = "resubmission_allowed", nullable = false)
    private boolean resubmissionAllowed;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt;

    protected SubmissionReview() {
    }

    public SubmissionReview(
            UUID submissionId,
            UUID reviewedByAdminId,
            ReviewDecision decision,
            String rejectionNote,
            boolean resubmissionAllowed) {
        this.id = UUID.randomUUID();
        this.submissionId = submissionId;
        this.reviewedByAdminId = reviewedByAdminId;
        this.decision = decision;
        this.rejectionNote = rejectionNote;
        this.resubmissionAllowed = resubmissionAllowed;
        this.reviewedAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        if (reviewedAt == null) {
            reviewedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getSubmissionId() {
        return submissionId;
    }

    public UUID getReviewedByAdminId() {
        return reviewedByAdminId;
    }

    public ReviewDecision getDecision() {
        return decision;
    }

    public String getRejectionNote() {
        return rejectionNote;
    }

    public boolean isResubmissionAllowed() {
        return resubmissionAllowed;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }
}

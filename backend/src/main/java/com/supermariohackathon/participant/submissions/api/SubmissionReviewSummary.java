package com.supermariohackathon.participant.submissions.api;

import com.supermariohackathon.entity.ReviewDecision;
import java.time.Instant;
import java.util.UUID;

public record SubmissionReviewSummary(
        ReviewDecision decision,
        String rejectionNote,
        boolean resubmissionAllowed,
        UUID reviewedByAdminId,
        Instant reviewedAt) {
}

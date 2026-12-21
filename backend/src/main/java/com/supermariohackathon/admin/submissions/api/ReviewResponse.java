package com.supermariohackathon.admin.submissions.api;

import com.supermariohackathon.entity.ReviewDecision;
import java.time.Instant;
import java.util.UUID;

public record ReviewResponse(
        UUID id,
        UUID submissionId,
        ReviewDecision decision,
        String rejectionNote,
        boolean resubmissionAllowed,
        UUID reviewedByAdminId,
        Instant reviewedAt) {
}

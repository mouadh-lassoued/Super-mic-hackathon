package com.supermariohackathon.admin.submissions.api;

import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import java.time.Instant;
import java.util.UUID;

public record SubmissionVersionSummary(
        UUID id,
        int versionNumber,
        SubmissionStatus status,
        Instant submittedAt,
        SubmissionReviewSummary review) {
}

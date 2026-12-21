package com.supermariohackathon.admin.submissions.api;

import com.supermariohackathon.entity.SubmissionStatus;
import java.time.Instant;
import java.util.UUID;

public record AdminSubmissionSummaryResponse(
        UUID id,
        UUID teamId,
        String teamName,
        String phaseCode,
        int versionNumber,
        SubmissionStatus status,
        Instant submittedAt,
        Boolean resubmissionAllowed,
        Instant reviewedAt) {
}

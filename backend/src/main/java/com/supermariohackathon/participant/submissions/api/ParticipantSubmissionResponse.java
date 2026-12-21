package com.supermariohackathon.participant.submissions.api;

import com.supermariohackathon.entity.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ParticipantSubmissionResponse(
        UUID id,
        String phaseCode,
        int versionNumber,
        SubmissionStatus status,
        Instant submittedAt,
        List<SubmissionFileSummary> files,
        List<SubmissionLinkSummary> links,
        SubmissionReviewSummary review) {
}

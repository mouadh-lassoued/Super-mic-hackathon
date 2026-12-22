package com.supermariohackathon.admin.submissions.api;

import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.participant.auth.api.TeamSummary;
import com.supermariohackathon.participant.submissions.api.GenericLink;
import com.supermariohackathon.participant.submissions.api.SubmissionLinkSummary;
import com.supermariohackathon.participant.submissions.api.SubmissionReviewSummary;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AdminSubmissionDetailResponse(
        UUID id,
        TeamSummary team,
        String phaseCode,
        int versionNumber,
        SubmissionStatus status,
        Instant submittedAt,
        Map<String, String> texts,
        List<SubmissionLinkSummary> links,
        List<GenericLink> genericLinks,
        SubmissionReviewSummary review,
        List<SubmissionVersionSummary> versions) {
}

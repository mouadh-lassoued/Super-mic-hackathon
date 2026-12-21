package com.supermariohackathon.participant.auth.api;

import com.supermariohackathon.entity.SubmissionStatus;
import java.time.Instant;

public record SubmissionState(
        Integer versionNumber,
        SubmissionStatus status,
        String rejectionNote,
        Boolean resubmissionAllowed,
        Instant submittedAt) {
}

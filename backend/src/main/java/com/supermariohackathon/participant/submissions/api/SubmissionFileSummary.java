package com.supermariohackathon.participant.submissions.api;

import com.supermariohackathon.entity.FileRole;
import java.time.Instant;
import java.util.UUID;

public record SubmissionFileSummary(
        UUID id,
        FileRole fileRole,
        String originalFilename,
        String mimeType,
        long sizeBytes,
        String sha256,
        Instant uploadedAt) {
}

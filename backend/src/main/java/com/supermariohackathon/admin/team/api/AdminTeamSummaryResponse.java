package com.supermariohackathon.admin.team.api;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AdminTeamSummaryResponse(
        UUID id,
        String name,
        int memberCount,
        Map<String, Boolean> phases,
        long activeParticipantSessionCount,
        Instant createdAt,
        Instant updatedAt) {
}

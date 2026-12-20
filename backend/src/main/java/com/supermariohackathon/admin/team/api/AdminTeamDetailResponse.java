package com.supermariohackathon.admin.team.api;

import com.supermariohackathon.admin.phase.api.PhaseAccessResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminTeamDetailResponse(
        UUID id,
        String name,
        int memberCount,
        List<AdminTeamMemberResponse> members,
        List<PhaseAccessResponse> phases,
        long activeParticipantSessionCount,
        Instant createdAt,
        Instant updatedAt) {
}

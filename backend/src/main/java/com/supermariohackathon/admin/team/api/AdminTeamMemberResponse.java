package com.supermariohackathon.admin.team.api;

import java.time.Instant;
import java.util.UUID;

public record AdminTeamMemberResponse(
        UUID id,
        String fullName,
        String email,
        String university,
        String phone,
        Instant createdAt,
        Instant updatedAt) {
}

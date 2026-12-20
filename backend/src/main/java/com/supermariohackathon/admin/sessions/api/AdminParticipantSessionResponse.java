package com.supermariohackathon.admin.sessions.api;

import java.time.Instant;
import java.util.UUID;

public record AdminParticipantSessionResponse(
        UUID id,
        Instant createdAt,
        Instant lastSeenAt,
        Instant expiresAt,
        Instant revokedAt,
        boolean active) {
}

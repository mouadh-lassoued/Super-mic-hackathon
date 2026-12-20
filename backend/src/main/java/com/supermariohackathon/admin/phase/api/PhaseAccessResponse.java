package com.supermariohackathon.admin.phase.api;

import java.time.Instant;
import java.util.UUID;

public record PhaseAccessResponse(
        String phaseCode,
        boolean unlocked,
        Instant unlockedAt,
        UUID updatedByAdminId,
        Instant updatedAt) {
}

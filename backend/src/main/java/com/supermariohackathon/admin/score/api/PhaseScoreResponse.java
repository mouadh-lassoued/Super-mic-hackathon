package com.supermariohackathon.admin.score.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PhaseScoreResponse(
        String phaseCode,
        boolean scored,
        BigDecimal score,
        Integer maxScore,
        UUID enteredByAdminId,
        UUID updatedByAdminId,
        Instant createdAt,
        Instant updatedAt) {
}

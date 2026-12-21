package com.supermariohackathon.admin.score.api;

import java.util.Map;
import java.util.UUID;

public record TeamScoresResponse(
        UUID teamId,
        String teamName,
        Map<String, PhaseScoreResponse> phases,
        ScoreTotalResponse total) {
}

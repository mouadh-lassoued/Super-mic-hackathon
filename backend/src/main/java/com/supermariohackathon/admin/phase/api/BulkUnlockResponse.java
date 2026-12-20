package com.supermariohackathon.admin.phase.api;

import java.util.List;
import java.util.UUID;

public record BulkUnlockResponse(
        String phaseCode,
        boolean allTeams,
        int affectedCount,
        List<UUID> affectedTeamIds) {
}

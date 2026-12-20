package com.supermariohackathon.admin.phase.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record BulkUnlockRequest(
        List<@NotNull UUID> teamIds,
        Boolean allTeams,
        @NotNull @Min(0) Integer expectedAffectedCount) {
}

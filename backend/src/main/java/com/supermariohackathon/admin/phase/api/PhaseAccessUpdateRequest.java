package com.supermariohackathon.admin.phase.api;

import jakarta.validation.constraints.NotNull;

public record PhaseAccessUpdateRequest(
        @NotNull Boolean unlocked) {
}

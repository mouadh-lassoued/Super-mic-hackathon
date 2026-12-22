package com.supermariohackathon.admin.team.api;

import java.util.UUID;

public record ResendCodeResponse(
        UUID teamId,
        int codeGeneration,
        boolean regenerated,
        int queuedDeliveryCount) {
}

package com.supermariohackathon.admin.phase.api;

public record PhaseResponse(
        String code,
        String label,
        Integer maxScore,
        boolean controllable,
        int sortOrder) {
}

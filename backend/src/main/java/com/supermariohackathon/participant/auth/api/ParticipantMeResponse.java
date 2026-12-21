package com.supermariohackathon.participant.auth.api;

import java.util.Map;

public record ParticipantMeResponse(
        TeamSummary team,
        Map<String, PhaseState> phases,
        Map<String, SubmissionState> submissions) {
}

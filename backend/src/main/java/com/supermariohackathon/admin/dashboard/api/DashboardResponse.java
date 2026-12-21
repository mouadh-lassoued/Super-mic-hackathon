package com.supermariohackathon.admin.dashboard.api;

import java.math.BigDecimal;
import java.util.Map;

public record DashboardResponse(
        Teams teams,
        Map<String, Long> phaseAccessUnlocked,
        Submissions submissions,
        Scores scores,
        Sessions sessions) {

    public record Teams(long totalTeams, long totalMembers) {
    }

    public record Submissions(long pendingReview, long approved, long rejected, long resubmissionAllowed) {
    }

    public record Scores(long fullyScoredTeams, BigDecimal averageTotal) {
    }

    public record Sessions(long activeParticipantSessions) {
    }
}

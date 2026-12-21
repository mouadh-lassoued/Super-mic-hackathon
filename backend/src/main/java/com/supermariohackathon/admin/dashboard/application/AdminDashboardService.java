package com.supermariohackathon.admin.dashboard.application;

import com.supermariohackathon.admin.dashboard.api.DashboardResponse;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.PhaseScore;
import com.supermariohackathon.entity.SubmissionStatus;
import com.supermariohackathon.repository.ParticipantSessionRepository;
import com.supermariohackathon.repository.PhaseScoreRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminDashboardService {

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final SubmissionRepository submissionRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final PhaseScoreRepository phaseScoreRepository;
    private final ParticipantSessionRepository participantSessionRepository;

    public AdminDashboardService(
            TeamRepository teamRepository,
            TeamMemberRepository teamMemberRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            SubmissionRepository submissionRepository,
            SubmissionReviewRepository submissionReviewRepository,
            PhaseScoreRepository phaseScoreRepository,
            ParticipantSessionRepository participantSessionRepository) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.submissionRepository = submissionRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.phaseScoreRepository = phaseScoreRepository;
        this.participantSessionRepository = participantSessionRepository;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        DashboardResponse.Teams teams =
                new DashboardResponse.Teams(teamRepository.count(), teamMemberRepository.count());

        Map<String, Long> unlockedByPhase = new LinkedHashMap<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            unlockedByPhase.put(phaseCode.name(), 0L);
        }
        for (Object[] row : teamPhaseAccessRepository.countUnlockedGroupedByPhase()) {
            unlockedByPhase.put((String) row[0], ((Number) row[1]).longValue());
        }

        Map<SubmissionStatus, Long> submissionCounts = submissionRepository.countGroupedByStatus().stream()
                .collect(Collectors.toMap(row -> (SubmissionStatus) row[0], row -> ((Number) row[1]).longValue()));
        DashboardResponse.Submissions submissions = new DashboardResponse.Submissions(
                submissionCounts.getOrDefault(SubmissionStatus.PENDING_REVIEW, 0L),
                submissionCounts.getOrDefault(SubmissionStatus.APPROVED, 0L),
                submissionCounts.getOrDefault(SubmissionStatus.REJECTED, 0L),
                submissionReviewRepository.countByResubmissionAllowedTrue());

        Map<UUID, List<PhaseScore>> scoresByTeam = phaseScoreRepository.findAll().stream()
                .collect(Collectors.groupingBy(PhaseScore::getTeamId));
        int controllablePhaseCount = PhaseCode.values().length;
        long fullyScoredTeams = 0;
        BigDecimal completeTotalSum = BigDecimal.ZERO;
        for (List<PhaseScore> teamScores : scoresByTeam.values()) {
            if (teamScores.size() == controllablePhaseCount) {
                fullyScoredTeams++;
                completeTotalSum = completeTotalSum.add(teamScores.stream()
                        .map(PhaseScore::getScore)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
            }
        }
        BigDecimal averageTotal = fullyScoredTeams == 0
                ? null
                : completeTotalSum.divide(BigDecimal.valueOf(fullyScoredTeams), 2, RoundingMode.HALF_UP);
        DashboardResponse.Scores scores = new DashboardResponse.Scores(fullyScoredTeams, averageTotal);

        DashboardResponse.Sessions sessions =
                new DashboardResponse.Sessions(participantSessionRepository.countActive(Instant.now()));

        return new DashboardResponse(teams, unlockedByPhase, submissions, scores, sessions);
    }
}

package com.supermariohackathon.participant.auth.application;

import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionReview;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.participant.auth.api.ParticipantMeResponse;
import com.supermariohackathon.participant.auth.api.PhaseState;
import com.supermariohackathon.participant.auth.api.SubmissionState;
import com.supermariohackathon.participant.auth.api.TeamSummary;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.RateLimitService;
import com.supermariohackathon.security.TeamCodeCrypto;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParticipantAuthService {

    private final TeamRepository teamRepository;
    private final TeamPhaseAccessRepository phaseAccessRepository;
    private final SubmissionRepository submissionRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final TeamCodeCrypto codeCrypto;
    private final ParticipantSessionService sessionService;
    private final RateLimitService rateLimitService;
    private final SecurityProperties properties;

    public ParticipantAuthService(
            TeamRepository teamRepository,
            TeamPhaseAccessRepository phaseAccessRepository,
            SubmissionRepository submissionRepository,
            SubmissionReviewRepository submissionReviewRepository,
            TeamCodeCrypto codeCrypto,
            ParticipantSessionService sessionService,
            RateLimitService rateLimitService,
            SecurityProperties properties) {
        this.teamRepository = teamRepository;
        this.phaseAccessRepository = phaseAccessRepository;
        this.submissionRepository = submissionRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.codeCrypto = codeCrypto;
        this.sessionService = sessionService;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
    }

    @Transactional
    public VerifiedParticipant verify(String rawCode, String clientIp) {
        String ipKey = "participant-verify:ip:" + clientIp;
        if (!rateLimitService.isAllowed(
                ipKey,
                properties.participantVerifyMaxAttempts(),
                properties.participantVerifyRateLimitWindow())) {
            throw rateLimited();
        }

        Team team = teamRepository.findByVerificationCodeHash(codeCrypto.hash(rawCode))
                .orElseThrow(() -> {
                    rateLimitService.recordFailure(ipKey, properties.participantVerifyRateLimitWindow());
                    return new ApiException(
                            HttpStatus.UNAUTHORIZED, "INVALID_TEAM_CODE", "Invalid team code");
                });
        String rawToken = sessionService.create(team.getId());
        return new VerifiedParticipant(rawToken, buildState(team));
    }

    private ApiException rateLimited() {
        return new ApiException(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "Too many verification attempts. Please try again later.");
    }

    @Transactional(readOnly = true)
    public ParticipantMeResponse getState(UUID teamId) {
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        return buildState(team);
    }

    private ParticipantMeResponse buildState(Team team) {
        Map<String, PhaseState> phases = new LinkedHashMap<>();
        for (PhaseCode phase : PhaseCode.values()) {
            phases.put(phase.name(), new PhaseState(false));
        }
        for (TeamPhaseAccess access : phaseAccessRepository.findByTeamId(team.getId())) {
            phases.put(access.getPhaseCode(), new PhaseState(access.isUnlocked()));
        }
        Map<String, SubmissionState> submissions = new LinkedHashMap<>();
        for (PhaseCode phase : PhaseCode.values()) {
            Submission latest = submissionRepository
                    .findFirstByTeamIdAndPhaseCodeOrderByVersionNumberDesc(team.getId(), phase.name())
                    .orElse(null);
            if (latest == null) {
                submissions.put(phase.name(), null);
                continue;
            }
            SubmissionReview review =
                    submissionReviewRepository.findBySubmissionId(latest.getId()).orElse(null);
            submissions.put(phase.name(), new SubmissionState(
                    latest.getVersionNumber(),
                    latest.getStatus(),
                    review == null ? null : review.getRejectionNote(),
                    review == null ? null : review.isResubmissionAllowed(),
                    latest.getSubmittedAt()));
        }
        return new ParticipantMeResponse(new TeamSummary(team.getId(), team.getName()), phases, submissions);
    }

    public record VerifiedParticipant(String rawToken, ParticipantMeResponse state) {
    }
}

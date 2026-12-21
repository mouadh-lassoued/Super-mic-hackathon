package com.supermariohackathon.admin.score.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.score.api.PhaseScoreResponse;
import com.supermariohackathon.admin.score.api.ScoreTotalResponse;
import com.supermariohackathon.admin.score.api.TeamScoresResponse;
import com.supermariohackathon.admin.score.api.UpdateScoreRequest;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.entity.Phase;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.PhaseScore;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.repository.PhaseRepository;
import com.supermariohackathon.repository.PhaseScoreRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminScoreService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int TOTAL_MAX_SCORE = 100;

    private final TeamRepository teamRepository;
    private final PhaseRepository phaseRepository;
    private final PhaseScoreRepository phaseScoreRepository;
    private final AuditLogWriter auditLogWriter;

    public AdminScoreService(
            TeamRepository teamRepository,
            PhaseRepository phaseRepository,
            PhaseScoreRepository phaseScoreRepository,
            AuditLogWriter auditLogWriter) {
        this.teamRepository = teamRepository;
        this.phaseRepository = phaseRepository;
        this.phaseScoreRepository = phaseScoreRepository;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional(readOnly = true)
    public TeamScoresResponse teamScores(UUID teamId) {
        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        return buildTeamScores(team, phaseScoreRepository.findByTeamId(teamId), controllablePhaseMaxScores());
    }

    @Transactional
    public TeamScoresResponse updateScore(
            UUID teamId, String rawPhaseCode, UpdateScoreRequest request, AdminPrincipal principal) {
        PhaseCode phaseCode = parseControllablePhase(rawPhaseCode);
        Team team = teamRepository.findByIdForUpdate(teamId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));
        Phase phase = phaseRepository.findById(phaseCode.name())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase"));
        int maxScore = phase.getMaxScore();

        BigDecimal score = request.score();
        if (score == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "score is required");
        }
        if (score.stripTrailingZeros().scale() > 2) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "score supports at most two decimal places");
        }
        if (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(BigDecimal.valueOf(maxScore)) > 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SCORE_OUT_OF_RANGE",
                    "score must be between 0 and " + maxScore + " for " + phaseCode.name());
        }

        PhaseScore existing = phaseScoreRepository
                .findByTeamIdAndPhaseCode(teamId, phaseCode.name())
                .orElse(null);
        if (existing != null && existing.getScore().compareTo(score) == 0) {
            return buildTeamScores(team, phaseScoreRepository.findByTeamId(teamId), controllablePhaseMaxScores());
        }

        Map<String, Object> newValue = new LinkedHashMap<>();
        newValue.put("score", score);
        newValue.put("maxScore", maxScore);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("teamId", teamId);
        metadata.put("phaseCode", phaseCode.name());
        String entityId = teamId + ":" + phaseCode.name();

        if (existing == null) {
            phaseScoreRepository.saveAndFlush(new PhaseScore(teamId, phaseCode, score, principal.adminId()));
            auditLogWriter.record(
                    principal.adminId(), "SCORE_ENTERED", "PHASE_SCORE", entityId, null, newValue, metadata);
        } else {
            Map<String, Object> oldValue = new LinkedHashMap<>();
            oldValue.put("score", existing.getScore());
            oldValue.put("maxScore", maxScore);
            existing.update(score, principal.adminId());
            phaseScoreRepository.saveAndFlush(existing);
            auditLogWriter.record(
                    principal.adminId(), "SCORE_UPDATED", "PHASE_SCORE", entityId, oldValue, newValue, metadata);
        }

        return buildTeamScores(team, phaseScoreRepository.findByTeamId(teamId), controllablePhaseMaxScores());
    }

    @Transactional(readOnly = true)
    public PageResponse<TeamScoresResponse> list(int page, int size) {
        if (page < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "page must be greater than or equal to 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        Page<Team> teams = teamRepository.findAllOrdered(PageRequest.of(page, size));
        Map<String, Short> maxScores = controllablePhaseMaxScores();
        List<UUID> teamIds = teams.getContent().stream().map(Team::getId).toList();
        Map<UUID, List<PhaseScore>> scoresByTeam = teamIds.isEmpty()
                ? Map.of()
                : phaseScoreRepository.findByTeamIdIn(teamIds).stream()
                        .collect(Collectors.groupingBy(PhaseScore::getTeamId));
        List<TeamScoresResponse> items = teams.getContent().stream()
                .map(team -> buildTeamScores(
                        team, scoresByTeam.getOrDefault(team.getId(), List.of()), maxScores))
                .toList();
        return new PageResponse<>(
                items, teams.getNumber(), teams.getSize(), teams.getTotalElements(), teams.getTotalPages());
    }

    private TeamScoresResponse buildTeamScores(Team team, List<PhaseScore> scores, Map<String, Short> maxScores) {
        Map<String, PhaseScore> byPhase = scores.stream()
                .collect(Collectors.toMap(PhaseScore::getPhaseCode, Function.identity()));
        Map<String, PhaseScoreResponse> phases = new LinkedHashMap<>();
        BigDecimal sum = null;
        int scoredCount = 0;
        for (Map.Entry<String, Short> entry : maxScores.entrySet()) {
            String phaseCode = entry.getKey();
            int maxScore = entry.getValue().intValue();
            PhaseScore score = byPhase.get(phaseCode);
            if (score == null) {
                phases.put(phaseCode, new PhaseScoreResponse(
                        phaseCode, false, null, maxScore, null, null, null, null));
            } else {
                phases.put(phaseCode, new PhaseScoreResponse(
                        phaseCode,
                        true,
                        score.getScore(),
                        maxScore,
                        score.getEnteredByAdminId(),
                        score.getUpdatedByAdminId(),
                        score.getCreatedAt(),
                        score.getUpdatedAt()));
                sum = sum == null ? score.getScore() : sum.add(score.getScore());
                scoredCount++;
            }
        }
        boolean complete = scoredCount == maxScores.size();
        return new TeamScoresResponse(
                team.getId(), team.getName(), phases, new ScoreTotalResponse(sum, TOTAL_MAX_SCORE, complete));
    }

    private Map<String, Short> controllablePhaseMaxScores() {
        Map<String, Short> maxScores = new LinkedHashMap<>();
        for (Phase phase : phaseRepository.findAllByOrderBySortOrderAsc()) {
            if (phase.isControllable()) {
                maxScores.put(phase.getCode(), phase.getMaxScore());
            }
        }
        return maxScores;
    }

    private PhaseCode parseControllablePhase(String rawPhaseCode) {
        if (rawPhaseCode == null || rawPhaseCode.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase");
        }
        String normalized = rawPhaseCode.trim().toUpperCase(Locale.ROOT);
        if ("REGISTER".equals(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PHASE_NOT_CONTROLLABLE",
                    "REGISTER is not scored");
        }
        try {
            return PhaseCode.valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase");
        }
    }
}

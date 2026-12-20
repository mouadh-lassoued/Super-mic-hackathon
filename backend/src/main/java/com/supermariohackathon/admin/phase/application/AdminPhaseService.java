package com.supermariohackathon.admin.phase.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.phase.api.BulkUnlockRequest;
import com.supermariohackathon.admin.phase.api.BulkUnlockResponse;
import com.supermariohackathon.admin.phase.api.PhaseAccessResponse;
import com.supermariohackathon.admin.phase.api.PhaseAccessUpdateRequest;
import com.supermariohackathon.admin.phase.api.PhaseResponse;
import com.supermariohackathon.entity.Phase;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.repository.PhaseRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminPhaseService {

    private final PhaseRepository phaseRepository;
    private final TeamRepository teamRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final AuditLogWriter auditLogWriter;

    public AdminPhaseService(
            PhaseRepository phaseRepository,
            TeamRepository teamRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            AuditLogWriter auditLogWriter) {
        this.phaseRepository = phaseRepository;
        this.teamRepository = teamRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional(readOnly = true)
    public List<PhaseResponse> listPhases() {
        return phaseRepository.findAllByOrderBySortOrderAsc().stream()
                .map(this::toPhaseResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PhaseAccessResponse> getTeamPhaseAccess(UUID teamId) {
        if (!teamRepository.existsById(teamId)) {
            throw teamNotFound();
        }
        Map<String, TeamPhaseAccess> accessByCode = teamPhaseAccessRepository.findByTeamId(teamId).stream()
                .collect(Collectors.toMap(TeamPhaseAccess::getPhaseCode, Function.identity()));
        return Arrays.stream(PhaseCode.values())
                .map(code -> {
                    TeamPhaseAccess access = accessByCode.get(code.name());
                    return access == null
                            ? new PhaseAccessResponse(code.name(), false, null, null, null)
                            : toAccessResponse(access);
                })
                .toList();
    }

    @Transactional
    public PhaseAccessResponse updatePhaseAccess(
            UUID teamId,
            String rawPhaseCode,
            PhaseAccessUpdateRequest request,
            AdminPrincipal principal) {
        PhaseCode phase = parseControllablePhase(rawPhaseCode);
        if (request.unlocked() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "unlocked is required");
        }
        Team team = teamRepository.findByIdForUpdate(teamId).orElseThrow(this::teamNotFound);
        TeamPhaseAccess access = teamPhaseAccessRepository
                .findByTeamIdAndPhaseCode(team.getId(), phase.name())
                .orElseGet(() -> new TeamPhaseAccess(team.getId(), phase));

        boolean desired = request.unlocked();
        if (access.isUnlocked() == desired) {
            if (access.getUpdatedAt() == null) {
                teamPhaseAccessRepository.saveAndFlush(access);
            }
            return toAccessResponse(access);
        }

        Map<String, Object> oldValue = phaseSnapshot(access);
        Instant now = Instant.now();
        access.setUnlocked(desired, principal.adminId(), now);
        teamPhaseAccessRepository.saveAndFlush(access);

        auditLogWriter.record(
                principal.adminId(),
                desired ? "PHASE_UNLOCKED" : "PHASE_LOCKED",
                "TEAM_PHASE_ACCESS",
                entityId(team.getId(), phase),
                oldValue,
                phaseSnapshot(access),
                Map.of("teamId", team.getId(), "phaseCode", phase.name()));
        return toAccessResponse(access);
    }

    @Transactional
    public BulkUnlockResponse bulkUnlock(
            String rawPhaseCode, BulkUnlockRequest request, AdminPrincipal principal) {
        PhaseCode phase = parseControllablePhase(rawPhaseCode);
        int expectedAffectedCount = validateBulkRequest(request);
        boolean allTeams = Boolean.TRUE.equals(request.allTeams());
        List<UUID> requestedTeamIds = request.teamIds() == null
                ? List.of()
                : request.teamIds().stream().distinct().toList();

        List<Team> teams = allTeams
                ? teamRepository.findAllForUpdate()
                : lockSelectedTeams(requestedTeamIds);
        List<UUID> targetTeamIds = teams.stream().map(Team::getId).toList();

        if (targetTeamIds.isEmpty()) {
            if (expectedAffectedCount != 0) {
                throw bulkCountMismatch(0, phase);
            }
            return new BulkUnlockResponse(phase.name(), allTeams, 0, List.of());
        }

        Map<UUID, TeamPhaseAccess> accessByTeam = new HashMap<>();
        for (TeamPhaseAccess access :
                teamPhaseAccessRepository.findByTeamIdInAndPhaseCode(targetTeamIds, phase.name())) {
            accessByTeam.put(access.getTeamId(), access);
        }

        List<TeamPhaseAccess> toUnlock = new ArrayList<>();
        for (UUID teamId : targetTeamIds) {
            TeamPhaseAccess access = accessByTeam.get(teamId);
            if (access == null) {
                access = new TeamPhaseAccess(teamId, phase);
                accessByTeam.put(teamId, access);
            }
            if (!access.isUnlocked()) {
                toUnlock.add(access);
            }
        }

        if (toUnlock.size() != expectedAffectedCount) {
            throw bulkCountMismatch(toUnlock.size(), phase);
        }

        Instant now = Instant.now();
        List<UUID> affectedTeamIds = new ArrayList<>();
        List<Map<String, Object>> oldValues = new ArrayList<>();
        for (TeamPhaseAccess access : toUnlock) {
            oldValues.add(phaseSnapshot(access));
            access.setUnlocked(true, principal.adminId(), now);
            affectedTeamIds.add(access.getTeamId());
        }
        if (!toUnlock.isEmpty()) {
            teamPhaseAccessRepository.saveAllAndFlush(toUnlock);
            for (int index = 0; index < toUnlock.size(); index++) {
                TeamPhaseAccess access = toUnlock.get(index);
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("teamId", access.getTeamId());
                metadata.put("phaseCode", phase.name());
                metadata.put("bulk", true);
                auditLogWriter.record(
                        principal.adminId(),
                        "PHASE_UNLOCKED",
                        "TEAM_PHASE_ACCESS",
                        entityId(access.getTeamId(), phase),
                        oldValues.get(index),
                        phaseSnapshot(access),
                        metadata);
            }

            Map<String, Object> summaryNew = new LinkedHashMap<>();
            summaryNew.put("phaseCode", phase.name());
            summaryNew.put("allTeams", allTeams);
            summaryNew.put("affectedCount", affectedTeamIds.size());
            summaryNew.put("affectedTeamIds", affectedTeamIds);
            Map<String, Object> summaryMetadata = new LinkedHashMap<>();
            summaryMetadata.put("phaseCode", phase.name());
            summaryMetadata.put("allTeams", allTeams);
            summaryMetadata.put("requestedTeamIds", requestedTeamIds);
            summaryMetadata.put("expectedAffectedCount", expectedAffectedCount);
            summaryMetadata.put("affectedCount", affectedTeamIds.size());
            auditLogWriter.record(
                    principal.adminId(),
                    "PHASE_BULK_UNLOCKED",
                    "PHASE",
                    phase.name(),
                    null,
                    summaryNew,
                    summaryMetadata);
        }

        return new BulkUnlockResponse(phase.name(), allTeams, affectedTeamIds.size(), affectedTeamIds);
    }

    private int validateBulkRequest(BulkUnlockRequest request) {
        if (request.expectedAffectedCount() == null || request.expectedAffectedCount() < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "expectedAffectedCount must be greater than or equal to 0");
        }
        boolean allTeams = Boolean.TRUE.equals(request.allTeams());
        List<UUID> teamIds = request.teamIds();
        if (teamIds != null && teamIds.stream().anyMatch(Objects::isNull)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "BULK_SCOPE_INVALID", "teamIds must not contain null values");
        }
        boolean hasSelectedTeams = teamIds != null && !teamIds.isEmpty();
        if (allTeams && hasSelectedTeams) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BULK_SCOPE_INVALID",
                    "Provide either allTeams=true or teamIds, not both");
        }
        if (!allTeams && !hasSelectedTeams) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BULK_SCOPE_INVALID",
                    "Provide allTeams=true or at least one team ID");
        }
        return request.expectedAffectedCount();
    }

    private List<Team> lockSelectedTeams(List<UUID> requestedTeamIds) {
        List<Team> teams = teamRepository.findAllByIdInForUpdate(requestedTeamIds);
        if (teams.size() != requestedTeamIds.size()) {
            throw teamNotFound();
        }
        return teams;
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
                    "REGISTER is always open and cannot be locked or unlocked");
        }
        try {
            return PhaseCode.valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHASE", "Unknown phase");
        }
    }

    private Map<String, Object> phaseSnapshot(TeamPhaseAccess access) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("phaseCode", access.getPhaseCode());
        snapshot.put("unlocked", access.isUnlocked());
        snapshot.put("unlockedAt", access.getUnlockedAt());
        return snapshot;
    }

    private String entityId(UUID teamId, PhaseCode phase) {
        return teamId + ":" + phase.name();
    }

    private PhaseResponse toPhaseResponse(Phase phase) {
        return new PhaseResponse(
                phase.getCode(),
                phase.getLabel(),
                phase.getMaxScore() == null ? null : phase.getMaxScore().intValue(),
                phase.isControllable(),
                phase.getSortOrder());
    }

    private PhaseAccessResponse toAccessResponse(TeamPhaseAccess access) {
        return new PhaseAccessResponse(
                access.getPhaseCode(),
                access.isUnlocked(),
                access.getUnlockedAt(),
                access.getUpdatedByAdminId(),
                access.getUpdatedAt());
    }

    private ApiException teamNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found");
    }

    private ApiException bulkCountMismatch(int currentAffectedCount, PhaseCode phase) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("currentAffectedCount", currentAffectedCount);
        properties.put("phaseCode", phase.name());
        return new ApiException(
                HttpStatus.CONFLICT,
                "BULK_COUNT_MISMATCH",
                "Expected affected count does not match the current locked team count",
                properties);
    }
}

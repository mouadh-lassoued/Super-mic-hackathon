package com.supermariohackathon.admin.team.application;

import com.supermariohackathon.admin.audit.AuditLogWriter;
import com.supermariohackathon.admin.phase.api.PhaseAccessResponse;
import com.supermariohackathon.admin.team.api.AdminTeamDetailResponse;
import com.supermariohackathon.admin.team.api.AdminTeamMemberRequest;
import com.supermariohackathon.admin.team.api.AdminTeamMemberResponse;
import com.supermariohackathon.admin.team.api.AdminTeamSummaryResponse;
import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.admin.team.api.UpdateTeamRequest;
import com.supermariohackathon.entity.PhaseCode;
import com.supermariohackathon.entity.Submission;
import com.supermariohackathon.entity.SubmissionFile;
import com.supermariohackathon.entity.Team;
import com.supermariohackathon.entity.TeamMember;
import com.supermariohackathon.entity.TeamPhaseAccess;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.repository.ParticipantSessionRepository;
import com.supermariohackathon.repository.SubmissionFileRepository;
import com.supermariohackathon.repository.SubmissionLinkRepository;
import com.supermariohackathon.repository.SubmissionRepository;
import com.supermariohackathon.repository.SubmissionReviewRepository;
import com.supermariohackathon.repository.TeamMemberRepository;
import com.supermariohackathon.repository.TeamPhaseAccessRepository;
import com.supermariohackathon.repository.TeamRepository;
import com.supermariohackathon.security.AdminPrincipal;
import com.supermariohackathon.storage.FileStorage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminTeamService {

    private static final int MIN_MEMBERS = 3;
    private static final int MAX_MEMBERS = 5;
    private static final int MAX_PAGE_SIZE = 100;

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamPhaseAccessRepository teamPhaseAccessRepository;
    private final ParticipantSessionRepository participantSessionRepository;
    private final SubmissionRepository submissionRepository;
    private final SubmissionFileRepository submissionFileRepository;
    private final SubmissionLinkRepository submissionLinkRepository;
    private final SubmissionReviewRepository submissionReviewRepository;
    private final FileStorage fileStorage;
    private final AuditLogWriter auditLogWriter;

    public AdminTeamService(
            TeamRepository teamRepository,
            TeamMemberRepository teamMemberRepository,
            TeamPhaseAccessRepository teamPhaseAccessRepository,
            ParticipantSessionRepository participantSessionRepository,
            SubmissionRepository submissionRepository,
            SubmissionFileRepository submissionFileRepository,
            SubmissionLinkRepository submissionLinkRepository,
            SubmissionReviewRepository submissionReviewRepository,
            FileStorage fileStorage,
            AuditLogWriter auditLogWriter) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamPhaseAccessRepository = teamPhaseAccessRepository;
        this.participantSessionRepository = participantSessionRepository;
        this.submissionRepository = submissionRepository;
        this.submissionFileRepository = submissionFileRepository;
        this.submissionLinkRepository = submissionLinkRepository;
        this.submissionReviewRepository = submissionReviewRepository;
        this.fileStorage = fileStorage;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTeamSummaryResponse> list(String query, int page, int size) {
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

        String trimmedQuery = query == null ? "" : query.trim();
        Pageable pageable = PageRequest.of(page, size);
        Page<Team> teams = trimmedQuery.isEmpty()
                ? teamRepository.findAllOrdered(pageable)
                : teamRepository.search("%" + trimmedQuery.toLowerCase(Locale.ROOT) + "%", pageable);

        List<UUID> teamIds = teams.getContent().stream().map(Team::getId).toList();
        Map<UUID, Integer> memberCounts = new HashMap<>();
        Map<UUID, Map<String, Boolean>> phaseStates = new HashMap<>();
        Map<UUID, Long> activeSessions = new HashMap<>();

        if (!teamIds.isEmpty()) {
            for (TeamMember member : teamMemberRepository.findAllByTeamIdIn(teamIds)) {
                memberCounts.merge(member.getTeamId(), 1, Integer::sum);
            }
            for (TeamPhaseAccess access : teamPhaseAccessRepository.findByTeamIdIn(teamIds)) {
                phaseStates
                        .computeIfAbsent(access.getTeamId(), ignored -> defaultPhaseStates())
                        .put(access.getPhaseCode(), access.isUnlocked());
            }
            for (Object[] row : participantSessionRepository.countActiveByTeamIds(teamIds, Instant.now())) {
                activeSessions.put((UUID) row[0], ((Number) row[1]).longValue());
            }
        }

        List<AdminTeamSummaryResponse> items = new ArrayList<>();
        for (Team team : teams.getContent()) {
            items.add(new AdminTeamSummaryResponse(
                    team.getId(),
                    team.getName(),
                    memberCounts.getOrDefault(team.getId(), 0),
                    phaseStates.getOrDefault(team.getId(), defaultPhaseStates()),
                    activeSessions.getOrDefault(team.getId(), 0L),
                    team.getCreatedAt(),
                    team.getUpdatedAt()));
        }

        return new PageResponse<>(
                items,
                teams.getNumber(),
                teams.getSize(),
                teams.getTotalElements(),
                teams.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminTeamDetailResponse getTeam(UUID teamId) {
        Team team = teamRepository.findById(teamId).orElseThrow(this::teamNotFound);
        return buildDetail(team);
    }

    @Transactional
    public AdminTeamDetailResponse updateTeam(
            UUID teamId, UpdateTeamRequest request, AdminPrincipal principal) {
        Team team = lockTeam(teamId);
        String newName = request.name().trim();
        if (team.getName().equals(newName)) {
            return buildDetail(team);
        }
        if (teamRepository.existsByNameIgnoreCaseAndIdNot(newName, teamId)) {
            throw teamNameTaken();
        }

        Map<String, Object> oldValue = new LinkedHashMap<>();
        oldValue.put("name", team.getName());
        team.rename(newName);
        try {
            teamRepository.saveAndFlush(team);
        } catch (DataIntegrityViolationException exception) {
            throw teamNameTaken();
        }

        Map<String, Object> newValue = new LinkedHashMap<>();
        newValue.put("name", team.getName());
        auditLogWriter.record(
                principal.adminId(),
                "TEAM_UPDATED",
                "TEAM",
                team.getId().toString(),
                oldValue,
                newValue,
                Map.of("teamId", team.getId()));
        return buildDetail(team);
    }

    @Transactional
    public AdminTeamMemberResponse addMember(
            UUID teamId, AdminTeamMemberRequest request, AdminPrincipal principal) {
        lockTeam(teamId);
        if (teamMemberRepository.countByTeamId(teamId) >= MAX_MEMBERS) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TEAM_MEMBER_LIMIT_REACHED",
                    "A team cannot have more than 5 members");
        }

        NormalizedMember normalized = normalizeMember(request);
        if (teamMemberRepository.existsByEmailIgnoreCase(normalized.email())) {
            throw emailAlreadyRegistered();
        }

        TeamMember member = new TeamMember(
                teamId, normalized.fullName(), normalized.email(), normalized.university());
        try {
            teamMemberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            throw emailAlreadyRegistered();
        }

        auditLogWriter.record(
                principal.adminId(),
                "MEMBER_ADDED",
                "TEAM_MEMBER",
                member.getId().toString(),
                null,
                memberSnapshot(member),
                Map.of("teamId", teamId));
        return toMemberResponse(member);
    }

    @Transactional
    public AdminTeamMemberResponse updateMember(
            UUID teamId,
            UUID memberId,
            AdminTeamMemberRequest request,
            AdminPrincipal principal) {
        lockTeam(teamId);
        TeamMember member = teamMemberRepository
                .findByIdAndTeamId(memberId, teamId)
                .orElseThrow(this::memberNotFound);
        NormalizedMember normalized = normalizeMember(request);
        if (teamMemberRepository.existsByEmailIgnoreCaseAndIdNot(normalized.email(), memberId)) {
            throw emailAlreadyRegistered();
        }

        Map<String, Object> oldValue = memberSnapshot(member);
        member.update(normalized.fullName(), normalized.email(), normalized.university());
        try {
            teamMemberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            throw emailAlreadyRegistered();
        }

        auditLogWriter.record(
                principal.adminId(),
                "MEMBER_UPDATED",
                "TEAM_MEMBER",
                member.getId().toString(),
                oldValue,
                memberSnapshot(member),
                Map.of("teamId", teamId));
        return toMemberResponse(member);
    }

    @Transactional
    public void removeMember(UUID teamId, UUID memberId, AdminPrincipal principal) {
        lockTeam(teamId);
        TeamMember member = teamMemberRepository
                .findByIdAndTeamId(memberId, teamId)
                .orElseThrow(this::memberNotFound);
        if (teamMemberRepository.countByTeamId(teamId) <= MIN_MEMBERS) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TEAM_MEMBER_MINIMUM_REQUIRED",
                    "A team cannot have fewer than 3 members");
        }

        Map<String, Object> oldValue = memberSnapshot(member);
        teamMemberRepository.delete(member);
        teamMemberRepository.flush();
        auditLogWriter.record(
                principal.adminId(),
                "MEMBER_REMOVED",
                "TEAM_MEMBER",
                memberId.toString(),
                oldValue,
                null,
                Map.of("teamId", teamId));
    }

    @Transactional
    public void deleteTeam(UUID teamId, AdminPrincipal principal) {
        Team team = lockTeam(teamId);
        List<TeamMember> members = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(teamId);
        List<TeamPhaseAccess> accesses = teamPhaseAccessRepository.findByTeamId(teamId);
        List<Submission> submissions = submissionRepository.findByTeamId(teamId);
        List<UUID> submissionIds = submissions.stream().map(Submission::getId).toList();
        List<SubmissionFile> files = submissionIds.isEmpty()
                ? List.of()
                : submissionFileRepository.findBySubmissionIdIn(submissionIds);

        int storageCleanupFailures = 0;
        for (SubmissionFile file : files) {
            try {
                fileStorage.delete(file.getStorageBucket(), file.getStorageKey());
            } catch (RuntimeException exception) {
                storageCleanupFailures++;
            }
        }

        Map<String, Object> oldValue = new LinkedHashMap<>();
        oldValue.put("name", team.getName());
        oldValue.put("members", members.stream().map(this::memberSnapshot).toList());
        Map<String, Object> phaseStates = new LinkedHashMap<>();
        for (TeamPhaseAccess access : accesses) {
            phaseStates.put(access.getPhaseCode(), access.isUnlocked());
        }
        oldValue.put("phases", phaseStates);
        oldValue.put("submissionCount", submissions.size());
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("teamId", teamId);
        metadata.put("memberCount", members.size());
        metadata.put("submissionCount", submissions.size());
        metadata.put("storageCleanupFailures", storageCleanupFailures);
        auditLogWriter.record(
                principal.adminId(), "TEAM_DELETED", "TEAM", teamId.toString(), oldValue, null, metadata);

        if (!submissionIds.isEmpty()) {
            submissionReviewRepository.deleteBySubmissionIdIn(submissionIds);
            submissionLinkRepository.deleteBySubmissionIdIn(submissionIds);
            submissionFileRepository.deleteBySubmissionIdIn(submissionIds);
            // derived deletes are queued in the persistence context; flush them before the
            // immediate batch delete of submissions, which the child rows still reference
            submissionReviewRepository.flush();
            submissionRepository.deleteAllInBatch(submissions);
        }
        teamRepository.delete(team);
        teamRepository.flush();
    }

    private AdminTeamDetailResponse buildDetail(Team team) {
        List<TeamMember> members = teamMemberRepository.findByTeamIdOrderByCreatedAtAscIdAsc(team.getId());
        List<AdminTeamMemberResponse> memberResponses =
                members.stream().map(this::toMemberResponse).toList();
        Map<String, TeamPhaseAccess> accessByCode = teamPhaseAccessRepository.findByTeamId(team.getId()).stream()
                .collect(Collectors.toMap(TeamPhaseAccess::getPhaseCode, Function.identity()));
        List<PhaseAccessResponse> phases = Arrays.stream(PhaseCode.values())
                .map(code -> {
                    TeamPhaseAccess access = accessByCode.get(code.name());
                    return access == null
                            ? new PhaseAccessResponse(code.name(), false, null, null, null)
                            : toPhaseResponse(access);
                })
                .toList();
        long activeSessions =
                participantSessionRepository.countActiveByTeamId(team.getId(), Instant.now());
        return new AdminTeamDetailResponse(
                team.getId(),
                team.getName(),
                memberResponses.size(),
                memberResponses,
                phases,
                activeSessions,
                team.getCreatedAt(),
                team.getUpdatedAt());
    }

    private Team lockTeam(UUID teamId) {
        return teamRepository.findByIdForUpdate(teamId).orElseThrow(this::teamNotFound);
    }

    private NormalizedMember normalizeMember(AdminTeamMemberRequest request) {
        String fullName = request.fullName().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String university = request.university() == null || request.university().isBlank()
                ? null
                : request.university().trim();
        return new NormalizedMember(fullName, email, university);
    }

    private Map<String, Boolean> defaultPhaseStates() {
        Map<String, Boolean> states = new LinkedHashMap<>();
        for (PhaseCode phaseCode : PhaseCode.values()) {
            states.put(phaseCode.name(), false);
        }
        return states;
    }

    private Map<String, Object> memberSnapshot(TeamMember member) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("fullName", member.getFullName());
        snapshot.put("email", member.getEmail());
        snapshot.put("university", member.getUniversity());
        return snapshot;
    }

    private AdminTeamMemberResponse toMemberResponse(TeamMember member) {
        return new AdminTeamMemberResponse(
                member.getId(),
                member.getFullName(),
                member.getEmail(),
                member.getUniversity(),
                member.getCreatedAt(),
                member.getUpdatedAt());
    }

    private PhaseAccessResponse toPhaseResponse(TeamPhaseAccess access) {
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

    private ApiException memberNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "Team member not found");
    }

    private ApiException teamNameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "TEAM_NAME_TAKEN", "Team name is already registered");
    }

    private ApiException emailAlreadyRegistered() {
        return new ApiException(
                HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "A member email address is already registered");
    }

    private record NormalizedMember(String fullName, String email, String university) {
    }
}

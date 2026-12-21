package com.supermariohackathon.admin.team.api;

import com.supermariohackathon.admin.team.application.AdminTeamService;
import com.supermariohackathon.security.AdminPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/teams")
public class AdminTeamController {

    private final AdminTeamService teamService;

    public AdminTeamController(AdminTeamService teamService) {
        this.teamService = teamService;
    }

    @GetMapping
    public PageResponse<AdminTeamSummaryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return teamService.list(q, page, size);
    }

    @GetMapping("/{teamId}")
    public AdminTeamDetailResponse getTeam(@PathVariable UUID teamId) {
        return teamService.getTeam(teamId);
    }

    @PatchMapping("/{teamId}")
    public AdminTeamDetailResponse updateTeam(
            @PathVariable UUID teamId,
            @Valid @RequestBody UpdateTeamRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return teamService.updateTeam(teamId, request, principal);
    }

    @DeleteMapping("/{teamId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTeam(
            @PathVariable UUID teamId,
            @AuthenticationPrincipal AdminPrincipal principal) {
        teamService.deleteTeam(teamId, principal);
    }

    @PostMapping("/{teamId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTeamMemberResponse addMember(
            @PathVariable UUID teamId,
            @Valid @RequestBody AdminTeamMemberRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return teamService.addMember(teamId, request, principal);
    }

    @PatchMapping("/{teamId}/members/{memberId}")
    public AdminTeamMemberResponse updateMember(
            @PathVariable UUID teamId,
            @PathVariable UUID memberId,
            @Valid @RequestBody AdminTeamMemberRequest request,
            @AuthenticationPrincipal AdminPrincipal principal) {
        return teamService.updateMember(teamId, memberId, request, principal);
    }

    @DeleteMapping("/{teamId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @PathVariable UUID teamId,
            @PathVariable UUID memberId,
            @AuthenticationPrincipal AdminPrincipal principal) {
        teamService.removeMember(teamId, memberId, principal);
    }
}

package com.supermariohackathon.admin.sessions.api;

import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.security.AdminPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/teams/{teamId}/sessions")
public class AdminParticipantSessionController {

    private final ParticipantSessionService sessionService;

    public AdminParticipantSessionController(ParticipantSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping
    public List<AdminParticipantSessionResponse> list(@PathVariable UUID teamId) {
        Instant now = Instant.now();
        return sessionService.listForTeam(teamId).stream()
                .map(session -> new AdminParticipantSessionResponse(
                        session.getId(),
                        session.getCreatedAt(),
                        session.getLastSeenAt(),
                        session.getExpiresAt(),
                        session.getRevokedAt(),
                        session.isActive(now)))
                .toList();
    }

    @DeleteMapping("/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(
            @PathVariable UUID teamId,
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal AdminPrincipal principal) {
        sessionService.revokeForTeam(teamId, sessionId, principal.adminId());
    }
}

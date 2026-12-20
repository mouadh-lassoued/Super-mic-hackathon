package com.supermariohackathon.participant.auth.api;

import com.supermariohackathon.participant.auth.application.ParticipantAuthService;
import com.supermariohackathon.security.ParticipantPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/participant")
public class ParticipantMeController {

    private final ParticipantAuthService authService;

    public ParticipantMeController(ParticipantAuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public ParticipantMeResponse me(@AuthenticationPrincipal ParticipantPrincipal principal) {
        return authService.getState(principal.teamId());
    }
}

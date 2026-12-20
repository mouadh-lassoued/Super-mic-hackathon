package com.supermariohackathon.participant.auth.api;

import com.supermariohackathon.participant.auth.application.ParticipantAuthService;
import com.supermariohackathon.participant.auth.application.ParticipantAuthService.VerifiedParticipant;
import com.supermariohackathon.participant.auth.application.ParticipantSessionCookie;
import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.security.ParticipantPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/participant/auth")
public class ParticipantAuthController {

    private final ParticipantAuthService authService;
    private final ParticipantSessionService sessionService;
    private final ParticipantSessionCookie sessionCookie;

    public ParticipantAuthController(
            ParticipantAuthService authService,
            ParticipantSessionService sessionService,
            ParticipantSessionCookie sessionCookie) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.sessionCookie = sessionCookie;
    }

    @PostMapping("/verify")
    public ResponseEntity<ParticipantMeResponse> verify(
            @Valid @RequestBody ParticipantVerifyRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        VerifiedParticipant verified = authService.verify(request.code(), httpRequest.getRemoteAddr());
        ResponseCookie cookie = sessionCookie.create(verified.rawToken(), httpRequest.isSecure());
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ResponseEntity.ok(verified.state());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @AuthenticationPrincipal ParticipantPrincipal principal,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        sessionService.revoke(principal.sessionId());
        ResponseCookie cookie = sessionCookie.clear(httpRequest.isSecure());
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}

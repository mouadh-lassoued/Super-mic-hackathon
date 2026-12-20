package com.supermariohackathon.participant.auth.application;

import com.supermariohackathon.config.SecurityProperties;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class ParticipantSessionCookie {

    public static final String COOKIE_NAME = "PARTICIPANT_SESSION";
    private static final Duration DEFAULT_MAX_AGE = Duration.ofDays(30);

    private final SecurityProperties properties;

    public ParticipantSessionCookie(SecurityProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie create(String rawToken, boolean requestSecure) {
        Duration maxAge = properties.participantSessionCookieMaxAge() == null
                ? DEFAULT_MAX_AGE
                : properties.participantSessionCookieMaxAge();
        return ResponseCookie.from(COOKIE_NAME, rawToken)
                .httpOnly(true)
                .secure(properties.cookieSecure() || requestSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }

    public ResponseCookie clear(boolean requestSecure) {
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(properties.cookieSecure() || requestSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
    }
}

package com.supermariohackathon.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        String teamCodePepper,
        String teamCodeEncryptionKey,
        String bootstrapAdminEmail,
        String bootstrapAdminPassword,
        boolean cookieSecure,
        Duration participantSessionCookieMaxAge,
        int adminLoginMaxAttempts,
        Duration adminLoginRateLimitWindow,
        int participantVerifyMaxAttempts,
        Duration participantVerifyRateLimitWindow,
        int registrationMaxAttempts,
        Duration registrationRateLimitWindow) {
}

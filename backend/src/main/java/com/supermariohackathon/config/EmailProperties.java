package com.supermariohackathon.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.email")
public record EmailProperties(
        String resendApiKey,
        String fromAddress,
        String resendBaseUrl,
        boolean autoDispatch,
        boolean schedulerEnabled,
        long dispatchIntervalMs,
        int maxAttempts,
        long retryBaseDelaySeconds) {
}

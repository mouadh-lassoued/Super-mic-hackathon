package com.supermariohackathon.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String provider,
        String localRootDir,
        DataSize maxFileSize,
        String supabaseProjectUrl,
        String supabaseServiceRoleKey,
        String bucket,
        Duration signedUrlTtl) {
}

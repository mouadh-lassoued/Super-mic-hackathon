package com.supermariohackathon.storage;

import com.supermariohackathon.config.StorageProperties;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StorageConfig {

    @Bean
    FileStorage fileStorage(StorageProperties properties) {
        String provider = properties.provider() == null
                ? "local"
                : properties.provider().trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "local" -> new LocalFileStorage(properties);
            case "supabase" -> new SupabaseFileStorage(properties);
            default -> throw new IllegalStateException("Unknown storage provider: " + properties.provider());
        };
    }
}

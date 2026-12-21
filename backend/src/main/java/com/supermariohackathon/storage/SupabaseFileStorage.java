package com.supermariohackathon.storage;

import com.supermariohackathon.config.StorageProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class SupabaseFileStorage implements FileStorage {

    private final RestClient restClient;
    private final String projectUrl;
    private final String serviceRoleKey;

    public SupabaseFileStorage(StorageProperties properties) {
        if (properties.supabaseProjectUrl() == null || properties.supabaseProjectUrl().isBlank()) {
            throw new IllegalStateException("SUPABASE_PROJECT_URL must be configured for supabase storage");
        }
        if (properties.supabaseServiceRoleKey() == null || properties.supabaseServiceRoleKey().isBlank()) {
            throw new IllegalStateException("SUPABASE_SERVICE_ROLE_KEY must be configured for supabase storage");
        }
        this.projectUrl = properties.supabaseProjectUrl().replaceAll("/+$", "");
        this.serviceRoleKey = properties.supabaseServiceRoleKey();
        this.restClient = RestClient.builder()
                .baseUrl(projectUrl + "/storage/v1")
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + serviceRoleKey)
                .defaultHeader("apikey", serviceRoleKey)
                .build();
    }

    @Override
    public void store(String bucket, String key, byte[] content, String mimeType) {
        try {
            restClient.post()
                    .uri("/object/{bucket}/{key}", bucket, key)
                    .contentType(MediaType.parseMediaType(mimeType))
                    .header("x-upsert", "false")
                    .body(content)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new StorageException("Supabase upload failed", exception);
        }
    }

    @Override
    public DownloadUrl downloadUrl(String bucket, String key, String filename, String mimeType, Duration ttl) {
        try {
            SignedUrlResponse response = restClient.post()
                    .uri("/object/sign/{bucket}/{key}", bucket, key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("expiresIn", Math.max(1, ttl.toSeconds())))
                    .retrieve()
                    .body(SignedUrlResponse.class);
            if (response == null || response.signedURL() == null || response.signedURL().isBlank()) {
                throw new StorageException("Supabase did not return a signed URL");
            }
            String path = response.signedURL().startsWith("/")
                    ? response.signedURL()
                    : "/" + response.signedURL();
            return new DownloadUrl(projectUrl + "/storage/v1" + path, Instant.now().plus(ttl));
        } catch (RestClientException exception) {
            throw new StorageException("Supabase signed URL request failed", exception);
        }
    }

    @Override
    public byte[] read(String bucket, String key) {
        try {
            byte[] content = restClient.get()
                    .uri("/object/{bucket}/{key}", bucket, key)
                    .retrieve()
                    .body(byte[].class);
            if (content == null) {
                throw new StorageException("Supabase returned an empty object");
            }
            return content;
        } catch (RestClientException exception) {
            throw new StorageException("Supabase download failed", exception);
        }
    }

    @Override
    public void delete(String bucket, String key) {
        try {
            restClient.delete()
                    .uri("/object/{bucket}/{key}", bucket, key)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new StorageException("Supabase delete failed", exception);
        }
    }

    private record SignedUrlResponse(String signedURL) {
    }
}

package com.supermariohackathon.storage;

import java.time.Duration;
import java.time.Instant;

public interface FileStorage {

    void store(String bucket, String key, byte[] content, String mimeType);

    DownloadUrl downloadUrl(String bucket, String key, String filename, String mimeType, Duration ttl);

    byte[] read(String bucket, String key);

    void delete(String bucket, String key);

    record DownloadUrl(String url, Instant expiresAt) {
    }
}

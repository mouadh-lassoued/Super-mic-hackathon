package com.supermariohackathon.storage;

import com.supermariohackathon.config.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class LocalFileStorage implements FileStorage {

    private final Path root;
    private final Map<String, LocalDownload> downloads = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();

    public LocalFileStorage(StorageProperties properties) {
        String configuredRoot = properties.localRootDir() == null || properties.localRootDir().isBlank()
                ? "data/uploads"
                : properties.localRootDir();
        this.root = Path.of(configuredRoot).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException exception) {
            throw new StorageException("Unable to create local storage root " + root, exception);
        }
    }

    @Override
    public void store(String bucket, String key, byte[] content, String mimeType) {
        Path target = resolve(bucket, key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException exception) {
            throw new StorageException("Unable to write local file", exception);
        }
    }

    @Override
    public DownloadUrl downloadUrl(String bucket, String key, String filename, String mimeType, Duration ttl) {
        Instant now = Instant.now();
        downloads.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Instant expiresAt = now.plus(ttl);
        downloads.put(token, new LocalDownload(bucket, key, filename, mimeType, expiresAt));
        return new DownloadUrl("/api/v1/files/local/" + token, expiresAt);
    }

    public Optional<LocalDownload> consume(String token) {
        LocalDownload download = downloads.remove(token);
        if (download == null || !download.expiresAt().isAfter(Instant.now())) {
            return Optional.empty();
        }
        return Optional.of(download);
    }

    @Override
    public byte[] read(String bucket, String key) {
        try {
            return Files.readAllBytes(resolve(bucket, key));
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to read local file", exception);
        }
    }

    @Override
    public void delete(String bucket, String key) {
        try {
            Files.deleteIfExists(resolve(bucket, key));
        } catch (IOException exception) {
            throw new StorageException("Unable to delete local file", exception);
        }
    }

    private Path resolve(String bucket, String key) {
        Path target = root.resolve(bucket).resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new StorageException("Storage key escapes the storage root");
        }
        return target;
    }

    public record LocalDownload(String bucket, String key, String filename, String mimeType, Instant expiresAt) {
    }
}

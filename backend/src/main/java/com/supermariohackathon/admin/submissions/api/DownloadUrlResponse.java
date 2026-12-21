package com.supermariohackathon.admin.submissions.api;

import java.time.Instant;

public record DownloadUrlResponse(String url, Instant expiresAt) {
}

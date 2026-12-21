package com.supermariohackathon.admin.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLogResponse(
        long id,
        UUID actorAdminId,
        String action,
        String entityType,
        String entityId,
        Map<String, Object> oldValue,
        Map<String, Object> newValue,
        Map<String, Object> metadata,
        Instant createdAt) {
}

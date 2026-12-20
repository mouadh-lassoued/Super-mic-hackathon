package com.supermariohackathon.admin.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class AuditLogWriter {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditLogWriter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void record(
            UUID actorAdminId,
            String action,
            String entityType,
            String entityId,
            Object oldValue,
            Object newValue,
            Object metadata) {
        jdbcTemplate.update(
                "INSERT INTO audit_logs "
                        + "(actor_admin_id, action, entity_type, entity_id, old_value, new_value, metadata) "
                        + "VALUES (?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CAST(? AS jsonb))",
                actorAdminId,
                action,
                entityType,
                entityId,
                toJson(oldValue),
                toJson(newValue),
                toJson(metadata));
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to serialize audit log value", exception);
        }
    }
}

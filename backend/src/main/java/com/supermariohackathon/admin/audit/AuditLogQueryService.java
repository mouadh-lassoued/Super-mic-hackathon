package com.supermariohackathon.admin.audit;

import com.supermariohackathon.admin.team.api.PageResponse;
import com.supermariohackathon.exception.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class AuditLogQueryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditLogQueryService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(
            String action, String entityType, String entityId, UUID actorAdminId, int page, int size) {
        if (page < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "page must be greater than or equal to 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> arguments = new ArrayList<>();
        if (action != null && !action.isBlank()) {
            where.append(" AND action = ?");
            arguments.add(action.trim());
        }
        if (entityType != null && !entityType.isBlank()) {
            where.append(" AND entity_type = ?");
            arguments.add(entityType.trim());
        }
        if (entityId != null && !entityId.isBlank()) {
            where.append(" AND entity_id = ?");
            arguments.add(entityId.trim());
        }
        if (actorAdminId != null) {
            where.append(" AND actor_admin_id = ?");
            arguments.add(actorAdminId);
        }

        Long total = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_logs" + where, Long.class, arguments.toArray());
        long totalElements = total == null ? 0 : total;

        List<Object> pageArguments = new ArrayList<>(arguments);
        pageArguments.add(size);
        pageArguments.add((long) page * size);
        List<AuditLogResponse> items = jdbcTemplate.query(
                "SELECT id, actor_admin_id, action, entity_type, entity_id, "
                        + "old_value::text AS old_value, new_value::text AS new_value, "
                        + "metadata::text AS metadata, created_at "
                        + "FROM audit_logs" + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                new AuditLogRowMapper(),
                pageArguments.toArray());

        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(items, page, size, totalElements, totalPages);
    }

    private class AuditLogRowMapper implements RowMapper<AuditLogResponse> {

        @Override
        public AuditLogResponse mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new AuditLogResponse(
                    rs.getLong("id"),
                    rs.getObject("actor_admin_id", UUID.class),
                    rs.getString("action"),
                    rs.getString("entity_type"),
                    rs.getString("entity_id"),
                    parseJson(rs.getString("old_value")),
                    parseJson(rs.getString("new_value")),
                    parseJson(rs.getString("metadata")),
                    rs.getTimestamp("created_at").toInstant());
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> parseJson(String json) {
            if (json == null) {
                return null;
            }
            return objectMapper.readValue(json, Map.class);
        }
    }
}

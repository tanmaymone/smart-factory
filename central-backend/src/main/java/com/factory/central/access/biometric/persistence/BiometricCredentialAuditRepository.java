package com.factory.central.access.biometric.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BiometricCredentialAuditRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public BiometricCredentialAuditRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void insert(
            UUID id,
            String targetActorId,
            String performedByActorId,
            String action,
            String entityId,
            String summary,
            Map<String, Object> details,
            Instant occurredAt) {
        String detailsJson = writeJson(details);
        jdbc.update(
                """
                INSERT INTO biometric_credential_audit (
                    id, target_actor_id, performed_by_actor_id, action, entity_id, summary, details_json, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                id,
                targetActorId,
                performedByActorId,
                action,
                entityId,
                summary,
                detailsJson,
                Timestamp.from(occurredAt));
    }

    private String writeJson(Map<String, Object> details) {
        try {
            return objectMapper.writeValueAsString(details == null ? Map.of() : details);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("invalid audit details", ex);
        }
    }
}
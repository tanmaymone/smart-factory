package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.ActorFaceReference;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ActorFaceReferenceRepository {

    private static final String COLUMNS = "actor_id, object_key, content_type, sha256_hex, updated_by, updated_at";

    private final JdbcTemplate jdbc;

    public ActorFaceReferenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ActorFaceReference> findById(String actorId) {
        List<ActorFaceReference> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM actor_face_reference WHERE actor_id = ?", this::mapRow, actorId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsById(String actorId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM actor_face_reference WHERE actor_id = ?)", Boolean.class, actorId);
        return Boolean.TRUE.equals(exists);
    }

    public ActorFaceReference save(ActorFaceReference reference) {
        jdbc.update(
                """
                INSERT INTO actor_face_reference (
                    actor_id, object_key, content_type, sha256_hex, updated_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (actor_id) DO UPDATE SET
                    object_key = EXCLUDED.object_key,
                    content_type = EXCLUDED.content_type,
                    sha256_hex = EXCLUDED.sha256_hex,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = EXCLUDED.updated_at
                """,
                ps -> {
                    ps.setString(1, reference.getActorId());
                    ps.setString(2, reference.getObjectKey());
                    ps.setString(3, reference.getContentType());
                    ps.setString(4, reference.getSha256Hex());
                    ps.setString(5, reference.getUpdatedBy());
                    ps.setObject(6, timestamptz(reference.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                });
        return reference;
    }

    public void delete(ActorFaceReference reference) {
        jdbc.update("DELETE FROM actor_face_reference WHERE actor_id = ?", reference.getActorId());
    }

    private ActorFaceReference mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new ActorFaceReference(
                rs.getString("actor_id"),
                rs.getString("object_key"),
                rs.getString("content_type"),
                rs.getString("sha256_hex"),
                rs.getString("updated_by"),
                instant(rs, "updated_at"));
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

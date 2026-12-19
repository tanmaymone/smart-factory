package com.factory.central.access;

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
public class ActorRepository {

    private static final String COLUMNS =
            "actor_id, display_name, role, password_hash, enabled, bootstrap, created_at, updated_at";

    private final JdbcTemplate jdbc;

    public ActorRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ActorEntity> findById(String actorId) {
        List<ActorEntity> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM actors WHERE actor_id = ?", this::mapRow, actorId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsById(String actorId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM actors WHERE actor_id = ?)", Boolean.class, actorId);
        return Boolean.TRUE.equals(exists);
    }

    public List<ActorEntity> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM actors ORDER BY actor_id ASC", this::mapRow);
    }

    public long count() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM actors", Long.class);
        return count == null ? 0L : count;
    }

    public long countByRole(ActorRole role) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM actors WHERE role = ?", Long.class, role.name());
        return count == null ? 0L : count;
    }

    public List<String> findEnabledIdsByRoleForUpdate(String role) {
        return jdbc.query(
                """
                SELECT actor_id FROM actors
                WHERE role = ? AND enabled = true
                ORDER BY actor_id FOR UPDATE
                """,
                (rs, rowNum) -> rs.getString("actor_id"),
                role);
    }

    public ActorEntity insert(ActorEntity actor) {
        jdbc.update(
                """
                INSERT INTO actors (
                    actor_id, display_name, role, password_hash, enabled, bootstrap, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> bind(ps, actor));
        return actor;
    }

    public int insertIgnore(ActorEntity actor) {
        return jdbc.update(
                """
                INSERT INTO actors (
                    actor_id, display_name, role, password_hash, enabled, bootstrap, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (actor_id) DO NOTHING
                """,
                ps -> bind(ps, actor));
    }

    public int update(ActorEntity actor) {
        return jdbc.update(
                """
                UPDATE actors
                   SET display_name = ?, role = ?, password_hash = ?, enabled = ?, bootstrap = ?, updated_at = ?
                 WHERE actor_id = ?
                """,
                actor.getDisplayName(),
                actor.getRole().name(),
                actor.getPasswordHash(),
                actor.isEnabled(),
                actor.isBootstrap(),
                timestamptz(actor.getUpdatedAt()),
                actor.getActorId());
    }

    public ActorEntity save(ActorEntity actor) {
        if (existsById(actor.getActorId())) {
            update(actor);
        } else {
            insert(actor);
        }
        return actor;
    }

    private void bind(java.sql.PreparedStatement ps, ActorEntity actor) throws SQLException {
        ps.setString(1, actor.getActorId());
        ps.setString(2, actor.getDisplayName());
        ps.setString(3, actor.getRole().name());
        if (actor.getPasswordHash() == null) {
            ps.setNull(4, Types.VARCHAR);
        } else {
            ps.setString(4, actor.getPasswordHash());
        }
        ps.setBoolean(5, actor.isEnabled());
        ps.setBoolean(6, actor.isBootstrap());
        ps.setObject(7, timestamptz(actor.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
        ps.setObject(8, timestamptz(actor.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private ActorEntity mapRow(ResultSet rs, int rowNum) throws SQLException {
        return ActorEntity.loaded(
                rs.getString("actor_id"),
                rs.getString("display_name"),
                ActorRole.valueOf(rs.getString("role")),
                rs.getString("password_hash"),
                rs.getBoolean("enabled"),
                rs.getBoolean("bootstrap"),
                instant(rs, "created_at"),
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

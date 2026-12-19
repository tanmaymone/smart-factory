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
public class AuthSessionRepository {

    private static final String COLUMNS = "token_hash, actor_id, created_at, expires_at, revoked_at, login_method";

    private final JdbcTemplate jdbc;

    public AuthSessionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AuthSessionEntity> findById(String tokenHash) {
        List<AuthSessionEntity> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM auth_sessions WHERE token_hash = ?", this::mapRow, tokenHash);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<AuthSessionEntity> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM auth_sessions", this::mapRow);
    }

    public Optional<AuthSessionEntity> findActiveByTokenHash(String tokenHash, Instant now) {
        List<AuthSessionEntity> rows = jdbc.query(
                """
                SELECT %s FROM auth_sessions
                 WHERE token_hash = ?
                   AND revoked_at IS NULL
                   AND expires_at > ?
                """
                        .formatted(COLUMNS),
                this::mapRow,
                tokenHash,
                timestamptz(now));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public AuthSessionEntity save(AuthSessionEntity session) {
        jdbc.update(
                """
                INSERT INTO auth_sessions (token_hash, actor_id, created_at, expires_at, revoked_at, login_method)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    ps.setString(1, session.getTokenHash());
                    ps.setString(2, session.getActorId());
                    ps.setObject(3, timestamptz(session.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    ps.setObject(4, timestamptz(session.getExpiresAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    if (session.getRevokedAt() == null) {
                        ps.setNull(5, Types.TIMESTAMP_WITH_TIMEZONE);
                    } else {
                        ps.setObject(5, timestamptz(session.getRevokedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    }
                    ps.setString(6, session.getLoginMethod());
                });
        return session;
    }

    public int revokeByTokenHash(String tokenHash, Instant at) {
        return jdbc.update(
                """
                UPDATE auth_sessions
                   SET revoked_at = ?
                 WHERE token_hash = ?
                   AND revoked_at IS NULL
                """,
                timestamptz(at),
                tokenHash);
    }

    public int revokeAllForActor(String actorId, Instant at) {
        return jdbc.update(
                """
                UPDATE auth_sessions
                   SET revoked_at = ?
                 WHERE actor_id = ?
                   AND revoked_at IS NULL
                """,
                timestamptz(at),
                actorId);
    }

    public int deleteExpiredOrRevoked(Instant before) {
        return jdbc.update(
                "DELETE FROM auth_sessions WHERE expires_at < ? OR revoked_at IS NOT NULL", timestamptz(before));
    }

    private AuthSessionEntity mapRow(ResultSet rs, int rowNum) throws SQLException {
        return AuthSessionEntity.loaded(
                rs.getString("token_hash"),
                rs.getString("actor_id"),
                instant(rs, "created_at"),
                instant(rs, "expires_at"),
                instant(rs, "revoked_at"),
                rs.getString("login_method"));
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

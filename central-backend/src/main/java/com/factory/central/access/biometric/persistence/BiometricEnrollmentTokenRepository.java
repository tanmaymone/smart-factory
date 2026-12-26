package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.BiometricEnrollmentToken;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BiometricEnrollmentTokenRepository {

    private static final String COLUMNS =
            """
            id, actor_id, token_hash, token_prefix, issued_by, purpose, pending_challenge,
            pending_user_handle, challenge_expires_at, created_at, expires_at, consumed_at, revoked_at
            """;

    private final JdbcTemplate jdbc;

    public BiometricEnrollmentTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<BiometricEnrollmentToken> findById(UUID id) {
        List<BiometricEnrollmentToken> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_credential_enrollment_tokens WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<BiometricEnrollmentToken> findByTokenHash(String tokenHash) {
        List<BiometricEnrollmentToken> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_credential_enrollment_tokens WHERE token_hash = ?",
                this::mapRow,
                tokenHash);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<BiometricEnrollmentToken> findActiveByActorId(String actorId, Instant now) {
        return jdbc.query(
                """
                SELECT %s FROM logbook_credential_enrollment_tokens
                 WHERE actor_id = ?
                   AND consumed_at IS NULL
                   AND revoked_at IS NULL
                   AND expires_at > ?
                 ORDER BY created_at DESC
                """
                        .formatted(COLUMNS),
                this::mapRow,
                actorId,
                timestamptz(now));
    }

    public BiometricEnrollmentToken save(BiometricEnrollmentToken token) {
        if (findById(token.getId()).isPresent()) {
            jdbc.update(
                    """
                    UPDATE logbook_credential_enrollment_tokens
                       SET pending_challenge = ?,
                           pending_user_handle = ?,
                           challenge_expires_at = ?,
                           consumed_at = ?,
                           revoked_at = ?
                     WHERE id = ?
                    """,
                    ps -> {
                        setNullableBytes(ps, 1, token.getPendingChallenge());
                        setNullableBytes(ps, 2, token.getPendingUserHandle());
                        setNullableTimestamptz(ps, 3, token.getChallengeExpiresAt());
                        setNullableTimestamptz(ps, 4, token.getConsumedAt());
                        setNullableTimestamptz(ps, 5, token.getRevokedAt());
                        ps.setObject(6, token.getId());
                    });
        } else {
            jdbc.update(
                    """
                    INSERT INTO logbook_credential_enrollment_tokens (
                        id, actor_id, token_hash, token_prefix, issued_by, purpose, pending_challenge,
                        pending_user_handle, challenge_expires_at, created_at, expires_at, consumed_at, revoked_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    ps -> {
                        ps.setObject(1, token.getId());
                        ps.setString(2, token.getActorId());
                        ps.setString(3, token.getTokenHash());
                        ps.setString(4, token.getTokenPrefix());
                        ps.setString(5, token.getIssuedBy());
                        ps.setString(6, token.getPurpose());
                        setNullableBytes(ps, 7, token.getPendingChallenge());
                        setNullableBytes(ps, 8, token.getPendingUserHandle());
                        setNullableTimestamptz(ps, 9, token.getChallengeExpiresAt());
                        ps.setObject(10, timestamptz(token.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                        ps.setObject(11, timestamptz(token.getExpiresAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                        setNullableTimestamptz(ps, 12, token.getConsumedAt());
                        setNullableTimestamptz(ps, 13, token.getRevokedAt());
                    });
        }
        return token;
    }

    public int consumePendingToken(UUID id, Instant now, String purpose) {
        return jdbc.update(
                """
                UPDATE logbook_credential_enrollment_tokens
                   SET consumed_at = ?
                 WHERE id = ?
                   AND purpose = ?
                   AND consumed_at IS NULL
                   AND revoked_at IS NULL
                   AND expires_at > ?
                   AND challenge_expires_at > ?
                """,
                timestamptz(now),
                id,
                purpose,
                timestamptz(now),
                timestamptz(now));
    }

    public int consumeTokenCas(UUID id, Instant now, String purpose) {
        return jdbc.update(
                """
                UPDATE logbook_credential_enrollment_tokens
                   SET consumed_at = ?
                 WHERE id = ?
                   AND purpose = ?
                   AND consumed_at IS NULL
                   AND revoked_at IS NULL
                   AND expires_at > ?
                """,
                timestamptz(now),
                id,
                purpose,
                timestamptz(now));
    }

    private BiometricEnrollmentToken mapRow(ResultSet rs, int rowNum) throws SQLException {
        return BiometricEnrollmentToken.loaded(
                (UUID) rs.getObject("id"),
                rs.getString("actor_id"),
                rs.getString("token_hash"),
                rs.getString("token_prefix"),
                rs.getString("issued_by"),
                rs.getString("purpose"),
                rs.getBytes("pending_challenge"),
                rs.getBytes("pending_user_handle"),
                instant(rs, "challenge_expires_at"),
                instant(rs, "created_at"),
                instant(rs, "expires_at"),
                instant(rs, "consumed_at"),
                instant(rs, "revoked_at"));
    }

    private static void setNullableBytes(java.sql.PreparedStatement ps, int index, byte[] value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.BINARY);
        } else {
            ps.setBytes(index, value);
        }
    }

    private static void setNullableTimestamptz(java.sql.PreparedStatement ps, int index, Instant value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TIMESTAMP_WITH_TIMEZONE);
        } else {
            ps.setObject(index, timestamptz(value), Types.TIMESTAMP_WITH_TIMEZONE);
        }
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

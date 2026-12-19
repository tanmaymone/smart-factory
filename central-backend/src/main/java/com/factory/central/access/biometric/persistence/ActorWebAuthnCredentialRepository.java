package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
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
public class ActorWebAuthnCredentialRepository {

    private static final String COLUMNS =
            """
            id, actor_id, user_handle, credential_id, public_key_cose, sign_count,
            transports, label, created_at, last_used_at
            """;

    private final JdbcTemplate jdbc;

    public ActorWebAuthnCredentialRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ActorWebAuthnCredential> findByActorIdOrderByCreatedAtDesc(String actorId) {
        return jdbc.query(
                """
                SELECT %s FROM actor_webauthn_credentials
                 WHERE actor_id = ?
                 ORDER BY created_at DESC
                """
                        .formatted(COLUMNS),
                this::mapRow,
                actorId);
    }

    public Optional<ActorWebAuthnCredential> findByActorIdAndId(String actorId, UUID id) {
        List<ActorWebAuthnCredential> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM actor_webauthn_credentials WHERE actor_id = ? AND id = ?",
                this::mapRow,
                actorId,
                id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsByCredentialId(byte[] credentialId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM actor_webauthn_credentials WHERE credential_id = ?)",
                Boolean.class,
                credentialId);
        return Boolean.TRUE.equals(exists);
    }

    public Optional<ActorWebAuthnCredential> findByCredentialId(byte[] credentialId) {
        List<ActorWebAuthnCredential> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM actor_webauthn_credentials WHERE credential_id = ?",
                this::mapRow,
                credentialId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public ActorWebAuthnCredential save(ActorWebAuthnCredential credential) {
        jdbc.update(
                """
                INSERT INTO actor_webauthn_credentials (
                    id, actor_id, user_handle, credential_id, public_key_cose, sign_count,
                    transports, label, created_at, last_used_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    ps.setObject(1, credential.getId());
                    ps.setString(2, credential.getActorId());
                    ps.setBytes(3, credential.getUserHandle());
                    ps.setBytes(4, credential.getCredentialId());
                    ps.setBytes(5, credential.getPublicKeyCose());
                    ps.setLong(6, credential.getSignCount());
                    setNullableString(ps, 7, credential.getTransports());
                    setNullableString(ps, 8, credential.getLabel());
                    ps.setObject(9, timestamptz(credential.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    if (credential.getLastUsedAt() == null) {
                        ps.setNull(10, Types.TIMESTAMP_WITH_TIMEZONE);
                    } else {
                        ps.setObject(10, timestamptz(credential.getLastUsedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    }
                });
        return credential;
    }

    public void delete(ActorWebAuthnCredential credential) {
        jdbc.update("DELETE FROM actor_webauthn_credentials WHERE id = ?", credential.getId());
    }

    public int advanceSignCountAtomically(UUID id, long newSignCount, Instant usedAt) {
        return jdbc.update(
                """
                UPDATE actor_webauthn_credentials
                   SET sign_count = ?,
                       last_used_at = ?
                 WHERE id = ?
                   AND ((sign_count = 0 AND ? >= 0) OR ? > sign_count)
                """,
                newSignCount,
                timestamptz(usedAt),
                id,
                newSignCount,
                newSignCount);
    }

    private ActorWebAuthnCredential mapRow(ResultSet rs, int rowNum) throws SQLException {
        return ActorWebAuthnCredential.loaded(
                (UUID) rs.getObject("id"),
                rs.getString("actor_id"),
                rs.getBytes("user_handle"),
                rs.getBytes("credential_id"),
                rs.getBytes("public_key_cose"),
                rs.getLong("sign_count"),
                rs.getString("transports"),
                rs.getString("label"),
                instant(rs, "created_at"),
                instant(rs, "last_used_at"));
    }

    private static void setNullableString(java.sql.PreparedStatement ps, int index, String value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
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

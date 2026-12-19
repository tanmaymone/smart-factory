package com.factory.central.access;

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
public class EdgeSiteCredentialRepository {

    private static final String COLUMNS =
            "id, site_id, label, token_prefix, token_hash, created_by, created_at, revoked_at";

    private final JdbcTemplate jdbc;

    public EdgeSiteCredentialRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<EdgeSiteCredentialEntity> findById(UUID id) {
        List<EdgeSiteCredentialEntity> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM edge_site_credentials WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<EdgeSiteCredentialEntity> findActiveByTokenHash(String tokenHash) {
        List<EdgeSiteCredentialEntity> rows = jdbc.query(
                """
                SELECT %s FROM edge_site_credentials
                 WHERE token_hash = ? AND revoked_at IS NULL
                """
                        .formatted(COLUMNS),
                this::mapRow,
                tokenHash);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EdgeSiteCredentialEntity> findBySiteIdOrderByCreatedAtDesc(String siteId) {
        return jdbc.query(
                """
                SELECT %s FROM edge_site_credentials
                 WHERE site_id = ?
                 ORDER BY created_at DESC
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId);
    }

    public long countActiveBySiteId(String siteId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM edge_site_credentials WHERE site_id = ? AND revoked_at IS NULL",
                Long.class,
                siteId);
        return count == null ? 0L : count;
    }

    public Optional<EdgeSiteCredentialEntity> findActiveBySiteAndHash(String siteId, String tokenHash) {
        List<EdgeSiteCredentialEntity> rows = jdbc.query(
                """
                SELECT %s FROM edge_site_credentials
                 WHERE site_id = ? AND token_hash = ? AND revoked_at IS NULL
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId,
                tokenHash);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public EdgeSiteCredentialEntity insert(EdgeSiteCredentialEntity credential) {
        jdbc.update(
                """
                INSERT INTO edge_site_credentials (
                    id, site_id, label, token_prefix, token_hash, created_by, created_at, revoked_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    ps.setObject(1, credential.getId());
                    ps.setString(2, credential.getSiteId());
                    ps.setString(3, credential.getLabel());
                    ps.setString(4, credential.getTokenPrefix());
                    ps.setString(5, credential.getTokenHash());
                    ps.setString(6, credential.getCreatedBy());
                    ps.setObject(7, timestamptz(credential.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    if (credential.getRevokedAt() == null) {
                        ps.setNull(8, Types.TIMESTAMP_WITH_TIMEZONE);
                    } else {
                        ps.setObject(8, timestamptz(credential.getRevokedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    }
                });
        return credential;
    }

    public int revoke(UUID id, Instant at) {
        return jdbc.update(
                """
                UPDATE edge_site_credentials
                   SET revoked_at = ?
                 WHERE id = ?
                   AND revoked_at IS NULL
                """,
                timestamptz(at),
                id);
    }

    public EdgeSiteCredentialEntity save(EdgeSiteCredentialEntity credential) {
        if (findById(credential.getId()).isPresent()) {
            jdbc.update(
                    "UPDATE edge_site_credentials SET revoked_at = ? WHERE id = ?",
                    timestamptz(credential.getRevokedAt()),
                    credential.getId());
        } else {
            insert(credential);
        }
        return credential;
    }

    private EdgeSiteCredentialEntity mapRow(ResultSet rs, int rowNum) throws SQLException {
        return EdgeSiteCredentialEntity.loaded(
                (UUID) rs.getObject("id"),
                rs.getString("site_id"),
                rs.getString("label"),
                rs.getString("token_prefix"),
                rs.getString("token_hash"),
                rs.getString("created_by"),
                instant(rs, "created_at"),
                instant(rs, "revoked_at"));
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

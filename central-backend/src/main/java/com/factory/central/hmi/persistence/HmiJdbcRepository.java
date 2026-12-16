package com.factory.central.hmi.persistence;

import com.factory.central.hmi.domain.HmiVersionStatus;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class HmiJdbcRepository {

    private static final String VERSION_SELECT =
            """
            SELECT id, screen_id, version_number, status, revision, canvas_width, canvas_height,
                   background_object_key, background_content_type, elements_jsonb, referenced_tag_codes,
                   config_hash, owner_actor_id, created_by, created_at, published_by, published_at
              FROM hmi_screen_version
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public HmiJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void acquireLineAdvisoryLock(String siteId, String lineId) {
        RowCallbackHandler ignoreRow = rs -> {};
        jdbc.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))",
                Map.of("key", "hmi_line:" + siteId + ":" + lineId),
                ignoreRow);
    }

    public void enableScopeDelete() {
        RowCallbackHandler ignoreRow = rs -> {};
        jdbc.query(
                "SELECT set_config('smartfactory.hmi_scope_delete', 'on', true)", Map.of(), ignoreRow);
    }

    public int countScreensForLine(String siteId, String lineId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM hmi_screen WHERE site_id = :siteId AND line_id = :lineId",
                Map.of("siteId", siteId, "lineId", lineId),
                Integer.class);
        return n == null ? 0 : n;
    }

    public long countScreens(String siteId, String lineIdOrNull) {
        if (lineIdOrNull == null) {
            Long n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM hmi_screen WHERE site_id = :siteId",
                    Map.of("siteId", siteId),
                    Long.class);
            return n == null ? 0L : n;
        }
        return countScreensForLine(siteId, lineIdOrNull);
    }

    public void insertScreen(HmiScreenRow row) {
        jdbc.update(
                """
                INSERT INTO hmi_screen (id, site_id, line_id, screen_code, name, is_default, owner_actor_id, created_at, updated_at)
                VALUES (:id, :siteId, :lineId, :screenCode, :name, :isDefault, :ownerActorId, :createdAt, :updatedAt)
                """,
                screenParams(row));
    }

    public void updateScreenMeta(UUID screenId, String name, Boolean isDefault, Instant updatedAt) {
        MapSqlParameterSource p = new MapSqlParameterSource("id", screenId).addValue("updatedAt", Timestamp.from(updatedAt));
        if (name != null) {
            p.addValue("name", name);
            jdbc.update("UPDATE hmi_screen SET name = :name, updated_at = :updatedAt WHERE id = :id", p);
        }
        if (isDefault != null) {
            p.addValue("isDefault", isDefault);
            jdbc.update(
                    "UPDATE hmi_screen SET is_default = :isDefault, updated_at = :updatedAt WHERE id = :id", p);
        }
    }

    public void clearDefaultForLineExcept(String siteId, String lineId, UUID exceptId) {
        jdbc.update(
                """
                UPDATE hmi_screen SET is_default = FALSE, updated_at = NOW()
                 WHERE site_id = :siteId AND line_id = :lineId AND is_default AND id <> :exceptId
                """,
                Map.of("siteId", siteId, "lineId", lineId, "exceptId", exceptId));
    }

    public void clearDefaultForLine(String siteId, String lineId) {
        jdbc.update(
                """
                UPDATE hmi_screen SET is_default = FALSE, updated_at = NOW()
                 WHERE site_id = :siteId AND line_id = :lineId AND is_default
                """,
                Map.of("siteId", siteId, "lineId", lineId));
    }

    public Optional<HmiScreenRow> findScreen(UUID screenId) {
        return queryScreen("id = :id", Map.of("id", screenId));
    }

    public Optional<HmiScreenRow> lockScreenForUpdate(UUID screenId) {
        return queryScreen("id = :id FOR UPDATE", Map.of("id", screenId));
    }

    public List<HmiScreenRow> listScreens(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT id, site_id, line_id, screen_code, name, is_default, owner_actor_id, created_at, updated_at
                  FROM hmi_screen
                 WHERE site_id = :siteId AND line_id = :lineId
                 ORDER BY screen_code
                """,
                Map.of("siteId", siteId, "lineId", lineId),
                this::mapScreen);
    }

    public Optional<HmiScreenRow> findScreenByCode(String siteId, String lineId, String screenCode) {
        return queryScreen(
                "site_id = :siteId AND line_id = :lineId AND screen_code = :screenCode",
                Map.of("siteId", siteId, "lineId", lineId, "screenCode", screenCode));
    }

    public Optional<HmiScreenRow> findDefaultScreen(String siteId, String lineId) {
        return queryScreen(
                "site_id = :siteId AND line_id = :lineId AND is_default",
                Map.of("siteId", siteId, "lineId", lineId));
    }

    public void deleteScreen(UUID screenId) {
        jdbc.update("DELETE FROM hmi_screen WHERE id = :id", Map.of("id", screenId));
    }

    public List<String> collectBackgroundKeysForScreen(UUID screenId) {
        return jdbc.query(
                """
                SELECT DISTINCT background_object_key FROM hmi_screen_version
                 WHERE screen_id = :screenId AND background_object_key IS NOT NULL
                """,
                Map.of("screenId", screenId),
                (rs, rowNum) -> rs.getString(1));
    }

    public void deleteVersionsForScreen(UUID screenId) {
        jdbc.update(
                "DELETE FROM hmi_screen_version WHERE screen_id = :screenId",
                Map.of("screenId", screenId));
    }

    public Optional<HmiVersionRow> findVersion(UUID screenId, UUID versionId) {
        return queryVersion(
                "screen_id = :screenId AND id = :versionId",
                Map.of("screenId", screenId, "versionId", versionId));
    }

    public Optional<HmiVersionRow> lockVersionForUpdate(UUID screenId, UUID versionId) {
        return queryVersion(
                "screen_id = :screenId AND id = :versionId FOR UPDATE",
                Map.of("screenId", screenId, "versionId", versionId));
    }

    public Optional<HmiVersionRow> lockPublishedForUpdate(UUID screenId) {
        List<HmiVersionRow> rows = jdbc.query(
                VERSION_SELECT + " WHERE screen_id = :screenId AND status = 'PUBLISHED' FOR UPDATE",
                Map.of("screenId", screenId),
                this::mapVersion);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<HmiVersionRow> findPublished(UUID screenId) {
        return queryVersion("screen_id = :screenId AND status = 'PUBLISHED'", Map.of("screenId", screenId));
    }

    public Optional<HmiVersionRow> findDraft(UUID screenId) {
        return queryVersion("screen_id = :screenId AND status = 'DRAFT'", Map.of("screenId", screenId));
    }

    public List<HmiVersionRow> listVersions(UUID screenId) {
        return jdbc.query(
                VERSION_SELECT + " WHERE screen_id = :screenId ORDER BY version_number DESC",
                Map.of("screenId", screenId),
                this::mapVersion);
    }

    public int maxVersionNumber(UUID screenId) {
        Integer n = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) FROM hmi_screen_version WHERE screen_id = :screenId",
                Map.of("screenId", screenId),
                Integer.class);
        return n == null ? 0 : n;
    }

    public void insertVersion(HmiVersionRow row) {
        jdbc.update(
                """
                INSERT INTO hmi_screen_version (
                    id, screen_id, version_number, status, revision, canvas_width, canvas_height,
                    background_object_key, background_content_type, elements_jsonb, referenced_tag_codes,
                    config_hash, owner_actor_id, created_by, created_at, published_by, published_at)
                VALUES (
                    :id, :screenId, :versionNumber, :status, :revision, :canvasWidth, :canvasHeight,
                    :backgroundObjectKey, :backgroundContentType, CAST(:elementsJson AS jsonb), :referencedTagCodes,
                    :configHash, :ownerActorId, :createdBy, :createdAt, :publishedBy, :publishedAt)
                """,
                versionParams(row));
    }

    public void updateDraftVersion(HmiVersionRow row) {
        jdbc.update(
                """
                UPDATE hmi_screen_version SET
                    revision = :revision,
                    canvas_width = :canvasWidth,
                    canvas_height = :canvasHeight,
                    elements_jsonb = CAST(:elementsJson AS jsonb),
                    referenced_tag_codes = :referencedTagCodes
                 WHERE id = :id AND screen_id = :screenId AND status = 'DRAFT'
                """,
                new MapSqlParameterSource()
                        .addValue("id", row.id())
                        .addValue("screenId", row.screenId())
                        .addValue("revision", row.revision())
                        .addValue("canvasWidth", row.canvasWidth())
                        .addValue("canvasHeight", row.canvasHeight())
                        .addValue("elementsJson", row.elementsJson())
                        .addValue("referencedTagCodes", row.referencedTagCodes().toArray(new String[0])));
    }

    public void updateDraftBackground(
            UUID screenId, UUID versionId, int revision, String objectKey, String contentType) {
        jdbc.update(
                """
                UPDATE hmi_screen_version SET
                    revision = :revision,
                    background_object_key = :objectKey,
                    background_content_type = :contentType
                 WHERE id = :versionId AND screen_id = :screenId AND status = 'DRAFT'
                """,
                Map.of(
                        "screenId", screenId,
                        "versionId", versionId,
                        "revision", revision,
                        "objectKey", objectKey,
                        "contentType", contentType));
    }

    public void clearDraftBackground(UUID screenId, UUID versionId, int revision) {
        jdbc.update(
                """
                UPDATE hmi_screen_version SET
                    revision = :revision,
                    background_object_key = NULL,
                    background_content_type = NULL
                 WHERE id = :versionId AND screen_id = :screenId AND status = 'DRAFT'
                """,
                Map.of("screenId", screenId, "versionId", versionId, "revision", revision));
    }

    public void archivePublished(UUID versionId) {
        jdbc.update(
                "UPDATE hmi_screen_version SET status = 'ARCHIVED' WHERE id = :id AND status = 'PUBLISHED'",
                Map.of("id", versionId));
    }

    public void promoteToPublished(
            UUID screenId,
            UUID versionId,
            String configHash,
            String publishedBy,
            Instant publishedAt) {
        jdbc.update(
                """
                UPDATE hmi_screen_version SET
                    status = 'PUBLISHED',
                    config_hash = :configHash,
                    published_by = :publishedBy,
                    published_at = :publishedAt
                 WHERE id = :versionId AND screen_id = :screenId AND status = 'DRAFT'
                """,
                Map.of(
                        "screenId", screenId,
                        "versionId", versionId,
                        "configHash", configHash,
                        "publishedBy", publishedBy,
                        "publishedAt", Timestamp.from(publishedAt)));
    }

    public void deleteVersion(UUID screenId, UUID versionId) {
        jdbc.update(
                "DELETE FROM hmi_screen_version WHERE id = :versionId AND screen_id = :screenId",
                Map.of("screenId", screenId, "versionId", versionId));
    }

    public int countVersionsWithBackgroundKey(UUID screenId, String objectKey) {
        Integer n = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM hmi_screen_version
                 WHERE screen_id = :screenId AND background_object_key = :objectKey
                """,
                Map.of("screenId", screenId, "objectKey", objectKey),
                Integer.class);
        return n == null ? 0 : n;
    }

    public List<String> collectBackgroundKeys(String siteId, String lineIdOrNull) {
        if (lineIdOrNull == null) {
            return jdbc.query(
                    """
                    SELECT DISTINCT v.background_object_key FROM hmi_screen_version v
                      JOIN hmi_screen s ON s.id = v.screen_id
                     WHERE s.site_id = :siteId AND v.background_object_key IS NOT NULL
                    """,
                    Map.of("siteId", siteId),
                    (rs, rowNum) -> rs.getString(1));
        }
        return jdbc.query(
                """
                SELECT DISTINCT v.background_object_key FROM hmi_screen_version v
                  JOIN hmi_screen s ON s.id = v.screen_id
                 WHERE s.site_id = :siteId AND s.line_id = :lineId AND v.background_object_key IS NOT NULL
                """,
                Map.of("siteId", siteId, "lineId", lineIdOrNull),
                (rs, rowNum) -> rs.getString(1));
    }

    public void deleteVersionsForScope(String siteId, String lineIdOrNull) {
        if (lineIdOrNull == null) {
            jdbc.update(
                    """
                    DELETE FROM hmi_screen_version v USING hmi_screen s
                     WHERE v.screen_id = s.id AND s.site_id = :siteId
                    """,
                    Map.of("siteId", siteId));
            return;
        }
        jdbc.update(
                """
                DELETE FROM hmi_screen_version v USING hmi_screen s
                 WHERE v.screen_id = s.id AND s.site_id = :siteId AND s.line_id = :lineId
                """,
                Map.of("siteId", siteId, "lineId", lineIdOrNull));
    }

    public void deleteScreensForScope(String siteId, String lineIdOrNull) {
        if (lineIdOrNull == null) {
            jdbc.update("DELETE FROM hmi_screen WHERE site_id = :siteId", Map.of("siteId", siteId));
            return;
        }
        jdbc.update(
                "DELETE FROM hmi_screen WHERE site_id = :siteId AND line_id = :lineId",
                Map.of("siteId", siteId, "lineId", lineIdOrNull));
    }

    public Integer findPublishedVersionNumber(UUID screenId) {
        return jdbc.query(
                        "SELECT version_number FROM hmi_screen_version WHERE screen_id = :screenId AND status = 'PUBLISHED'",
                        Map.of("screenId", screenId),
                        (rs, rowNum) -> rs.getInt(1))
                .stream()
                .findFirst()
                .orElse(null);
    }

    private Optional<HmiScreenRow> queryScreen(String where, Map<String, ?> params) {
        List<HmiScreenRow> rows = jdbc.query(
                """
                SELECT id, site_id, line_id, screen_code, name, is_default, owner_actor_id, created_at, updated_at
                  FROM hmi_screen
                """
                        + " WHERE "
                        + where,
                params,
                this::mapScreen);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private Optional<HmiVersionRow> queryVersion(String where, Map<String, ?> params) {
        List<HmiVersionRow> rows = jdbc.query(VERSION_SELECT + " WHERE " + where, params, this::mapVersion);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private MapSqlParameterSource screenParams(HmiScreenRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("siteId", row.siteId())
                .addValue("lineId", row.lineId())
                .addValue("screenCode", row.screenCode())
                .addValue("name", row.name())
                .addValue("isDefault", row.isDefault())
                .addValue("ownerActorId", row.ownerActorId())
                .addValue("createdAt", Timestamp.from(row.createdAt()))
                .addValue("updatedAt", Timestamp.from(row.updatedAt()));
    }

    private MapSqlParameterSource versionParams(HmiVersionRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("screenId", row.screenId())
                .addValue("versionNumber", row.versionNumber())
                .addValue("status", row.status().name())
                .addValue("revision", row.revision())
                .addValue("canvasWidth", row.canvasWidth())
                .addValue("canvasHeight", row.canvasHeight())
                .addValue("backgroundObjectKey", row.backgroundObjectKey())
                .addValue("backgroundContentType", row.backgroundContentType())
                .addValue("elementsJson", row.elementsJson())
                .addValue("referencedTagCodes", row.referencedTagCodes().toArray(new String[0]))
                .addValue("configHash", row.configHash())
                .addValue("ownerActorId", row.ownerActorId())
                .addValue("createdBy", row.createdBy())
                .addValue("createdAt", Timestamp.from(row.createdAt()))
                .addValue("publishedBy", row.publishedBy())
                .addValue("publishedAt", row.publishedAt() == null ? null : Timestamp.from(row.publishedAt()));
    }

    private HmiScreenRow mapScreen(ResultSet rs, int rowNum) throws SQLException {
        return new HmiScreenRow(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("screen_code"),
                rs.getString("name"),
                rs.getBoolean("is_default"),
                rs.getString("owner_actor_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private HmiVersionRow mapVersion(ResultSet rs, int rowNum) throws SQLException {
        Array tagArray = rs.getArray("referenced_tag_codes");
        String[] tags = tagArray == null ? new String[0] : (String[]) tagArray.getArray();
        Timestamp pub = rs.getTimestamp("published_at");
        return new HmiVersionRow(
                rs.getObject("id", UUID.class),
                rs.getObject("screen_id", UUID.class),
                rs.getInt("version_number"),
                HmiVersionStatus.valueOf(rs.getString("status")),
                rs.getInt("revision"),
                rs.getInt("canvas_width"),
                rs.getInt("canvas_height"),
                rs.getString("background_object_key"),
                rs.getString("background_content_type"),
                rs.getString("elements_jsonb"),
                Arrays.asList(tags),
                rs.getString("config_hash"),
                rs.getString("owner_actor_id"),
                rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("published_by"),
                pub == null ? null : pub.toInstant());
    }
}
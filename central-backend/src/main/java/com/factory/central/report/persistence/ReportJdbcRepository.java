package com.factory.central.report.persistence;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReportJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ReportJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void enableScopeDelete() {
        RowCallbackHandler ignore = rs -> {};
        jdbc.query("SELECT set_config('smartfactory.report_scope_delete', 'on', true)", Map.of(), ignore);
    }

    public Optional<SiteBrandingRow> findBranding(String siteId) {
        return jdbc.query(
                        """
                        SELECT site_id, plant_display_name, logo_object_key, logo_content_type, logo_byte_size, updated_by, updated_at
                          FROM site_branding WHERE site_id = :siteId
                        """,
                        Map.of("siteId", siteId),
                        (rs, n) ->
                                new SiteBrandingRow(
                                        rs.getString("site_id"),
                                        rs.getString("plant_display_name"),
                                        rs.getString("logo_object_key"),
                                        rs.getString("logo_content_type"),
                                        (Integer) rs.getObject("logo_byte_size"),
                                        rs.getString("updated_by"),
                                        rs.getTimestamp("updated_at").toInstant()))
                .stream()
                .findFirst();
    }

    public void ensureBrandingRow(String siteId) {
        jdbc.update(
                "INSERT INTO site_branding (site_id) VALUES (:siteId) ON CONFLICT (site_id) DO NOTHING",
                Map.of("siteId", siteId));
    }

    public Optional<String> lockBrandingLogoKey(String siteId) {
        var rows = jdbc.query(
                "SELECT logo_object_key FROM site_branding WHERE site_id = :siteId FOR UPDATE",
                Map.of("siteId", siteId),
                (rs, n) -> rs.getString("logo_object_key"));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(rows.getFirst());
    }

    public void updateBrandingPlant(String siteId, String plantDisplayName, String actorId, Instant now) {
        jdbc.update(
                """
                UPDATE site_branding
                   SET plant_display_name = :plant, updated_by = :actor, updated_at = :now
                 WHERE site_id = :siteId
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("plant", plantDisplayName)
                        .addValue("actor", actorId)
                        .addValue("now", Timestamp.from(now)));
    }

    public void updateBrandingLogo(
            String siteId, String key, String contentType, int byteSize, String actorId, Instant now) {
        jdbc.update(
                """
                UPDATE site_branding
                   SET logo_object_key = :key, logo_content_type = :ct, logo_byte_size = :size,
                       updated_by = :actor, updated_at = :now
                 WHERE site_id = :siteId
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("key", key)
                        .addValue("ct", contentType)
                        .addValue("size", byteSize)
                        .addValue("actor", actorId)
                        .addValue("now", Timestamp.from(now)));
    }

    public void clearBrandingLogo(String siteId, String actorId, Instant now) {
        jdbc.update(
                """
                UPDATE site_branding
                   SET logo_object_key = NULL, logo_content_type = NULL, logo_byte_size = NULL,
                       updated_by = :actor, updated_at = :now
                 WHERE site_id = :siteId
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("actor", actorId)
                        .addValue("now", Timestamp.from(now)));
    }

    public List<String> collectLogoKeysForSite(String siteId) {
        return jdbc.query(
                "SELECT logo_object_key FROM site_branding WHERE site_id = :siteId AND logo_object_key IS NOT NULL",
                Map.of("siteId", siteId),
                (rs, n) -> rs.getString("logo_object_key"));
    }

    public void deleteBrandingForSite(String siteId) {
        jdbc.update("DELETE FROM site_branding WHERE site_id = :siteId", Map.of("siteId", siteId));
    }

    public UUID upsertFormatLock(String siteId, String lineId, UUID areaId, String scope, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO report_format (id, site_id, line_id, area_id, report_scope, created_at, updated_at)
                VALUES (:id, :siteId, :lineId, :areaId, :scope, :now, :now)
                ON CONFLICT (site_id, line_id, area_id, report_scope) DO NOTHING
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("siteId", siteId)
                        .addValue("lineId", lineId)
                        .addValue("areaId", areaId)
                        .addValue("scope", scope)
                        .addValue("now", Timestamp.from(now)));
        return jdbc.queryForObject(
                """
                SELECT id FROM report_format
                 WHERE site_id = :siteId AND line_id = :lineId AND area_id = :areaId AND report_scope = :scope
                 FOR UPDATE
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("lineId", lineId)
                        .addValue("areaId", areaId)
                        .addValue("scope", scope),
                UUID.class);
    }

    public UUID lockFormat(UUID formatId) {
        return jdbc.queryForObject(
                "SELECT id FROM report_format WHERE id = :id FOR UPDATE", Map.of("id", formatId), UUID.class);
    }

    public Optional<ReportFormatRow> findFormat(UUID formatId) {
        return jdbc.query(
                        "SELECT id, site_id, line_id, area_id, report_scope FROM report_format WHERE id = :id",
                        Map.of("id", formatId),
                        (rs, n) -> new ReportFormatRow(
                                (UUID) rs.getObject("id"),
                                rs.getString("site_id"),
                                rs.getString("line_id"),
                                (UUID) rs.getObject("area_id"),
                                rs.getString("report_scope")))
                .stream()
                .findFirst();
    }

    public boolean draftExists(UUID formatId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM report_format_version WHERE format_id = :fid AND status = 'DRAFT'",
                Map.of("fid", formatId),
                Integer.class);
        return n != null && n > 0;
    }

    public int nextVersionNumber(UUID formatId) {
        Integer max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) FROM report_format_version WHERE format_id = :fid",
                Map.of("fid", formatId),
                Integer.class);
        return (max == null ? 0 : max) + 1;
    }

    public void insertVersion(ReportVersionRow row) {
        jdbc.update(
                """
                INSERT INTO report_format_version (
                  id, format_id, version_number, status, draft_revision, doc_no, effective_date, caption_template,
                  format_config_jsonb, created_by, created_at)
                VALUES (
                  :id, :formatId, :versionNumber, 'DRAFT', :draftRevision, :docNo, :effectiveDate, :caption,
                  CAST(:config AS jsonb), :createdBy, :createdAt)
                """,
                versionParams(row));
    }

    public Optional<ReportVersionRow> findVersion(UUID versionId, UUID formatId) {
        return queryVersion("id = :vid AND format_id = :fid", Map.of("vid", versionId, "fid", formatId));
    }

    public Optional<ReportVersionRow> lockVersion(UUID versionId, UUID formatId) {
        return queryVersion("id = :vid AND format_id = :fid FOR UPDATE", Map.of("vid", versionId, "fid", formatId));
    }

    public Optional<ReportVersionRow> findPublished(UUID formatId) {
        return queryVersion("format_id = :fid AND status = 'PUBLISHED'", Map.of("fid", formatId));
    }

    public Optional<ReportVersionRow> findPublishedForScope(
            String siteId, String lineId, UUID areaId, String reportScope) {
        List<ReportVersionRow> rows = jdbc.query(
                """
                SELECT v.id, v.format_id, v.version_number, v.status, v.draft_revision, v.rev_no, v.doc_no,
                       v.effective_date, v.caption_template, v.format_config_jsonb::text AS config_json, v.config_hash,
                       v.created_by, v.created_at, v.published_by, v.published_at
                  FROM report_format_version v
                  JOIN report_format f ON f.id = v.format_id
                 WHERE f.site_id = :siteId AND f.line_id = :lineId AND f.area_id = :areaId
                   AND f.report_scope = :scope AND v.status = 'PUBLISHED'
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("lineId", lineId)
                        .addValue("areaId", areaId)
                        .addValue("scope", reportScope),
                (rs, n) -> mapVersion(rs));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<ReportVersionRow> findVersionById(UUID versionId) {
        return queryVersion("id = :id", Map.of("id", versionId));
    }

    public int updateDraft(ReportVersionRow row) {
        return jdbc.update(
                """
                UPDATE report_format_version
                   SET draft_revision = :draftRevision, doc_no = :docNo, effective_date = :effectiveDate,
                       caption_template = :caption, format_config_jsonb = CAST(:config AS jsonb)
                 WHERE id = :id AND format_id = :formatId AND status = 'DRAFT' AND draft_revision = :expected
                """,
                new MapSqlParameterSource()
                        .addValue("id", row.id())
                        .addValue("formatId", row.formatId())
                        .addValue("draftRevision", row.draftRevision())
                        .addValue("expected", row.draftRevision() - 1)
                        .addValue("docNo", row.docNo())
                        .addValue("effectiveDate", row.effectiveDate() == null ? null : Date.valueOf(row.effectiveDate()))
                        .addValue("caption", row.captionTemplate())
                        .addValue("config", row.formatConfigJson()));
    }

    public int deleteDraft(UUID versionId, UUID formatId) {
        return jdbc.update(
                "DELETE FROM report_format_version WHERE id = :id AND format_id = :fid AND status = 'DRAFT'",
                Map.of("id", versionId, "fid", formatId));
    }

    public void archivePublished(UUID formatId) {
        jdbc.update(
                "UPDATE report_format_version SET status = 'ARCHIVED' WHERE format_id = :fid AND status = 'PUBLISHED'",
                Map.of("fid", formatId));
    }

    public int nextRevNo(UUID formatId) {
        Integer max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(rev_no), 0) FROM report_format_version WHERE format_id = :fid",
                Map.of("fid", formatId),
                Integer.class);
        return (max == null ? 0 : max) + 1;
    }

    public int publishDraft(
            UUID versionId,
            UUID formatId,
            int expectedDraftRevision,
            int revNo,
            String docNo,
            LocalDate effectiveDate,
            String hash,
            String actorId,
            Instant now) {
        return jdbc.update(
                """
                UPDATE report_format_version
                   SET status = 'PUBLISHED', rev_no = :revNo, doc_no = :docNo, effective_date = :eff,
                       config_hash = :hash, published_by = :actor, published_at = :now
                 WHERE id = :id AND format_id = :formatId AND status = 'DRAFT' AND draft_revision = :expected
                """,
                new MapSqlParameterSource()
                        .addValue("id", versionId)
                        .addValue("formatId", formatId)
                        .addValue("expected", expectedDraftRevision)
                        .addValue("revNo", revNo)
                        .addValue("docNo", docNo)
                        .addValue("eff", Date.valueOf(effectiveDate))
                        .addValue("hash", hash)
                        .addValue("actor", actorId)
                        .addValue("now", Timestamp.from(now)));
    }

    public void purgeFormatsForLine(String siteId, String lineId) {
        jdbc.update(
                """
                DELETE FROM report_format_version v
                 USING report_format f
                 WHERE v.format_id = f.id AND f.site_id = :siteId AND f.line_id = :lineId
                """,
                Map.of("siteId", siteId, "lineId", lineId));
        jdbc.update(
                "DELETE FROM report_format WHERE site_id = :siteId AND line_id = :lineId",
                Map.of("siteId", siteId, "lineId", lineId));
    }

    public void purgeFormatsForSite(String siteId) {
        jdbc.update(
                """
                DELETE FROM report_format_version v
                 USING report_format f
                 WHERE v.format_id = f.id AND f.site_id = :siteId
                """,
                Map.of("siteId", siteId));
        jdbc.update("DELETE FROM report_format WHERE site_id = :siteId", Map.of("siteId", siteId));
    }

    public List<ReportVersionSummaryRow> listVersions(String siteId, String lineId, UUID areaId) {
        return jdbc.query(
                """
                SELECT f.id AS format_id, f.report_scope, v.id AS version_id, v.status, v.rev_no, v.version_number
                  FROM report_format f
                  JOIN report_format_version v ON v.format_id = f.id
                 WHERE f.site_id = :siteId AND f.line_id = :lineId AND f.area_id = :areaId
                 ORDER BY f.report_scope, v.version_number DESC
                """,
                new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("lineId", lineId)
                        .addValue("areaId", areaId),
                (rs, n) -> new ReportVersionSummaryRow(
                        (UUID) rs.getObject("format_id"),
                        (UUID) rs.getObject("version_id"),
                        rs.getString("report_scope"),
                        rs.getString("status"),
                        (Integer) rs.getObject("rev_no"),
                        rs.getInt("version_number")));
    }

    private Optional<ReportVersionRow> queryVersion(String where, Map<String, ?> params) {
        List<ReportVersionRow> rows = jdbc.query(
                """
                SELECT id, format_id, version_number, status, draft_revision, rev_no, doc_no, effective_date,
                       caption_template, format_config_jsonb::text AS config_json, config_hash,
                       created_by, created_at, published_by, published_at
                  FROM report_format_version WHERE %s
                """
                        .formatted(where),
                params,
                (rs, n) -> mapVersion(rs));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private ReportVersionRow mapVersion(java.sql.ResultSet rs) throws java.sql.SQLException {
        Date eff = rs.getDate("effective_date");
        Timestamp pub = rs.getTimestamp("published_at");
        Timestamp created = rs.getTimestamp("created_at");
        return new ReportVersionRow(
                (UUID) rs.getObject("id"),
                (UUID) rs.getObject("format_id"),
                rs.getInt("version_number"),
                rs.getString("status"),
                rs.getInt("draft_revision"),
                (Integer) rs.getObject("rev_no"),
                rs.getString("doc_no"),
                eff == null ? null : eff.toLocalDate(),
                rs.getString("caption_template"),
                rs.getString("config_json"),
                rs.getString("config_hash"),
                rs.getString("created_by"),
                created.toInstant(),
                rs.getString("published_by"),
                pub == null ? null : pub.toInstant());
    }

    private MapSqlParameterSource versionParams(ReportVersionRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("formatId", row.formatId())
                .addValue("versionNumber", row.versionNumber())
                .addValue("draftRevision", row.draftRevision())
                .addValue("docNo", row.docNo())
                .addValue(
                        "effectiveDate",
                        row.effectiveDate() == null ? null : Date.valueOf(row.effectiveDate()))
                .addValue("caption", row.captionTemplate())
                .addValue("config", row.formatConfigJson())
                .addValue("createdBy", row.createdBy())
                .addValue("createdAt", Timestamp.from(row.createdAt()));
    }

    public record SiteBrandingRow(
            String siteId,
            String plantDisplayName,
            String logoObjectKey,
            String logoContentType,
            Integer logoByteSize,
            String updatedBy,
            Instant updatedAt) {}

    public record ReportFormatRow(UUID id, String siteId, String lineId, UUID areaId, String reportScope) {}

    public record ReportVersionRow(
            UUID id,
            UUID formatId,
            int versionNumber,
            String status,
            int draftRevision,
            Integer revNo,
            String docNo,
            LocalDate effectiveDate,
            String captionTemplate,
            String formatConfigJson,
            String configHash,
            String createdBy,
            Instant createdAt,
            String publishedBy,
            Instant publishedAt) {}

    public record ReportVersionSummaryRow(
            UUID formatId, UUID versionId, String reportScope, String status, Integer revNo, int versionNumber) {}
}
package com.factory.central.logbook.persistence;

import com.factory.central.logbook.web.dto.LogbookMonitorDtos.CatalogRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ExportReadingRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LatestReadingRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookMonitorJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookMonitorJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<CatalogRow> findActiveCatalog(String siteId, String lineId) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT e.id AS equipment_id, e.site_id, e.line_id, a.name AS area_name,
                       e.business_id, e.qr_token,
                       p.id AS parameter_id, p.name AS parameter_name, p.unit, p.min_value, p.max_value,
                       p.linked_tag_id, p.discrepancy_delta
                  FROM logbook_equipment e
                  LEFT JOIN logbook_area a ON a.id = e.area_id
                  LEFT JOIN logbook_parameter p ON p.equipment_id = e.id AND p.active = TRUE
                 WHERE e.site_id = :siteId
                """);
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("siteId", siteId);
        appendLineFilter(sql, params, "e.line_id", lineId);
        sql.append(" AND e.active = TRUE");
        sql.append(
                " ORDER BY e.line_id ASC, COALESCE(a.name, '') ASC, e.business_id ASC, p.name ASC");
        return jdbcTemplate.query(sql.toString(), params, LogbookMonitorJdbcRepository::mapCatalogRow);
    }

    public List<LatestReadingRow> findLatestReadingsPerParameter(
            String siteId, String lineId, List<UUID> parameterIds, Instant from, Instant to) {
        if (parameterIds == null || parameterIds.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(
                """
                SELECT DISTINCT ON (r.parameter_id)
                       r.id, r.parameter_id, r.equipment_id,
                       r.value_text, r.value_numeric,
                       r.recorded_by, r.recorded_at, r.evidence_object_key
                  FROM logbook_reading r
                 WHERE r.site_id = :siteId
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(
                """
                 AND r.parameter_id IN (:parameterIds)
                 ORDER BY r.parameter_id, r.recorded_at DESC, r.id DESC
                """);
        params.addValue("parameterIds", parameterIds);
        return jdbcTemplate.query(sql.toString(), params, LogbookMonitorJdbcRepository::mapLatestReading);
    }

    public List<AdhocLatestRow> findLatestAdhocReadingsPerIdentity(
            String siteId, String lineId, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT DISTINCT ON (r.equipment_id, r.parameter_identity)
                       r.id, r.equipment_id, e.site_id, e.line_id, a.name AS area_name,
                       e.business_id, e.qr_token,
                       r.adhoc_name AS parameter_name, r.adhoc_unit AS unit,
                       r.value_text, r.value_numeric, r.recorded_by, r.recorded_at,
                       r.evidence_object_key
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  LEFT JOIN logbook_area a ON a.id = e.area_id
                 WHERE r.site_id = :siteId
                   AND r.parameter_id IS NULL
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(" AND r.recorded_at >= :from AND r.recorded_at <= :to");
        sql.append(
                " ORDER BY r.equipment_id, r.parameter_identity, r.recorded_at DESC, r.id DESC");
        return jdbcTemplate.query(sql.toString(), params, LogbookMonitorJdbcRepository::mapAdhocLatest);
    }

    public WindowSummaryRow countWindowSummary(String siteId, String lineId, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT COUNT(1) AS readings_count,
                       COUNT(DISTINCT r.recorded_by) AS operators_count
                  FROM logbook_reading r
                 WHERE r.site_id = :siteId
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(" AND r.recorded_at >= :from AND r.recorded_at <= :to");
        return jdbcTemplate.queryForObject(sql.toString(), params, (rs, rowNum) -> new WindowSummaryRow(
                rs.getLong("readings_count"), rs.getLong("operators_count")));
    }

    public List<RecentFeedRow> findRecentFeed(
            String siteId, String lineId, Instant from, Instant to, int limit) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT r.id, r.site_id, r.line_id, r.equipment_id,
                       e.business_id AS equipment_business_id, e.qr_token AS equipment_qr_token,
                       a.name AS area_name, r.parameter_id,
                       COALESCE(p.name, r.adhoc_name) AS parameter_name,
                       COALESCE(p.unit, r.adhoc_unit) AS unit,
                       p.min_value, p.max_value,
                       (r.parameter_id IS NULL) AS unregistered,
                       r.value_text, r.value_numeric, r.recorded_by, r.recorded_at,
                       r.evidence_object_key
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  LEFT JOIN logbook_area a ON a.id = e.area_id
                  LEFT JOIN logbook_parameter p ON p.id = r.parameter_id
                 WHERE r.site_id = :siteId
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(" AND r.recorded_at >= :from AND r.recorded_at <= :to");
        sql.append(" ORDER BY r.recorded_at DESC, r.id DESC LIMIT :limit");
        params.addValue("limit", limit);
        return jdbcTemplate.query(sql.toString(), params, LogbookMonitorJdbcRepository::mapRecentFeed);
    }

    public long countExportRows(String siteId, String lineId, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT COUNT(1)
                  FROM logbook_reading r
                 WHERE r.site_id = :siteId
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(" AND r.recorded_at >= :from AND r.recorded_at <= :to");
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count == null ? 0L : count;
    }

    public List<ExportReadingRow> findExportPage(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            Instant cursorRecordedAt,
            UUID cursorId,
            int pageSize) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT r.id, r.site_id, r.line_id, a.name AS area_name,
                       e.business_id AS equipment_business_id,
                       COALESCE(p.name, r.adhoc_name) AS parameter_name,
                       COALESCE(p.unit, r.adhoc_unit) AS unit,
                       p.min_value, p.max_value,
                       (r.parameter_id IS NULL) AS unregistered,
                       r.value_text, r.value_numeric, r.recorded_by, r.recorded_at,
                       r.client_captured_at, r.evidence_object_key,
                       rev.verdict AS review_verdict, rev.issues AS review_issues
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  LEFT JOIN logbook_area a ON a.id = e.area_id
                  LEFT JOIN logbook_parameter p ON p.id = r.parameter_id
                  LEFT JOIN logbook_evidence_review rev ON rev.reading_id = r.id
                 WHERE r.site_id = :siteId
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        appendLineFilter(sql, params, "r.line_id", lineId);
        sql.append(" AND r.recorded_at >= :from AND r.recorded_at <= :to");
        if (cursorRecordedAt != null && cursorId != null) {
            sql.append(" AND (r.recorded_at, r.id) > (:cursorRecordedAt, :cursorId)");
            params.addValue("cursorRecordedAt", Timestamp.from(cursorRecordedAt));
            params.addValue("cursorId", cursorId);
        }
        sql.append(" ORDER BY r.recorded_at ASC, r.id ASC LIMIT :pageSize");
        params.addValue("pageSize", pageSize);
        return jdbcTemplate.query(sql.toString(), params, LogbookMonitorJdbcRepository::mapExportRow);
    }

    private static void appendLineFilter(
            StringBuilder sql, MapSqlParameterSource params, String column, String lineId) {
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND ").append(column).append(" = :lineId");
            params.addValue("lineId", lineId);
        }
    }

    private static MapSqlParameterSource scopeTimeParams(
            String siteId, String lineId, Instant from, Instant to) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        if (lineId != null && !lineId.isBlank()) {
            params.addValue("lineId", lineId);
        }
        return params;
    }

    private static CatalogRow mapCatalogRow(ResultSet rs, int rowNum) throws SQLException {
        UUID parameterId = rs.getObject("parameter_id", UUID.class);
        return new CatalogRow(
                rs.getObject("equipment_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("area_name"),
                rs.getString("business_id"),
                rs.getObject("qr_token", UUID.class),
                parameterId,
                parameterId == null ? null : rs.getString("parameter_name"),
                parameterId == null ? null : rs.getString("unit"),
                parameterId == null ? null : (Double) rs.getObject("min_value"),
                parameterId == null ? null : (Double) rs.getObject("max_value"),
                parameterId == null ? null : rs.getObject("linked_tag_id", UUID.class),
                parameterId == null ? null : (Double) rs.getObject("discrepancy_delta"));
    }

    private static LatestReadingRow mapLatestReading(ResultSet rs, int rowNum) throws SQLException {
        return new LatestReadingRow(
                rs.getObject("id", UUID.class),
                rs.getObject("parameter_id", UUID.class),
                rs.getObject("equipment_id", UUID.class),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("recorded_by"),
                rs.getTimestamp("recorded_at").toInstant(),
                rs.getString("evidence_object_key"));
    }

    private static AdhocLatestRow mapAdhocLatest(ResultSet rs, int rowNum) throws SQLException {
        return new AdhocLatestRow(
                rs.getObject("id", UUID.class),
                rs.getObject("equipment_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("area_name"),
                rs.getString("business_id"),
                rs.getObject("qr_token", UUID.class),
                rs.getString("parameter_name"),
                rs.getString("unit"),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("recorded_by"),
                rs.getTimestamp("recorded_at").toInstant(),
                rs.getString("evidence_object_key"));
    }

    private static RecentFeedRow mapRecentFeed(ResultSet rs, int rowNum) throws SQLException {
        return new RecentFeedRow(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("area_name"),
                rs.getObject("equipment_id", UUID.class),
                rs.getString("equipment_business_id"),
                rs.getObject("equipment_qr_token", UUID.class),
                rs.getObject("parameter_id", UUID.class),
                rs.getString("parameter_name"),
                rs.getString("unit"),
                rs.getBoolean("unregistered"),
                (Double) rs.getObject("min_value"),
                (Double) rs.getObject("max_value"),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("recorded_by"),
                rs.getTimestamp("recorded_at").toInstant(),
                rs.getString("evidence_object_key"));
    }

    private static ExportReadingRow mapExportRow(ResultSet rs, int rowNum) throws SQLException {
        String evidenceKey = rs.getString("evidence_object_key");
        Timestamp clientCaptured = rs.getTimestamp("client_captured_at");
        return new ExportReadingRow(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("area_name"),
                rs.getString("equipment_business_id"),
                rs.getString("parameter_name"),
                rs.getString("unit"),
                rs.getBoolean("unregistered"),
                (Double) rs.getObject("min_value"),
                (Double) rs.getObject("max_value"),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("recorded_by"),
                rs.getTimestamp("recorded_at").toInstant(),
                clientCaptured == null ? null : clientCaptured.toInstant(),
                evidenceKey != null && !evidenceKey.isBlank(),
                rs.getString("review_verdict"),
                rs.getString("review_issues"));
    }

    public record WindowSummaryRow(long readingsCount, long operatorsCount) {}

    public record RecentFeedRow(
            UUID id,
            String siteId,
            String lineId,
            String areaName,
            UUID equipmentId,
            String equipmentBusinessId,
            UUID equipmentQrToken,
            UUID parameterId,
            String parameterName,
            String unit,
            boolean unregistered,
            Double minValue,
            Double maxValue,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            String evidenceObjectKey) {}

    public record AdhocLatestRow(
            UUID id,
            UUID equipmentId,
            String siteId,
            String lineId,
            String areaName,
            String businessId,
            UUID qrToken,
            String parameterName,
            String unit,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            String evidenceObjectKey) {}
}
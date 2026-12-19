package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookReading;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingHistoryPageResponse.ReadingHistoryItem;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesStatsBucket;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesStatsSummary;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesResponse.ReadingSeriesPoint;
import com.factory.central.trend.TrendInterval;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookReadingJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookReadingJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void acquireIdempotencyKeyLock(String idempotencyKey) {
        jdbcTemplate.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))",
                Map.of("key", idempotencyKey),
                rs -> null);
    }

    public boolean insertReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String adhocName,
            String adhocUnit,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            Instant clientCapturedAt,
            String evidenceObjectKey,
            String idempotencyKey) {
        String sql =
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
                    value_text, value_numeric, recorded_by, recorded_at, client_captured_at,
                    evidence_object_key, idempotency_key
                ) VALUES (
                    :id, :siteId, :lineId, :equipmentId, :parameterId, :adhocName, :adhocUnit,
                    :valueText, :valueNumeric, :recordedBy, :recordedAt, :clientCapturedAt,
                    :evidenceObjectKey, :idempotencyKey
                )
                ON CONFLICT (idempotency_key, parameter_identity) DO NOTHING
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("equipmentId", equipmentId)
                .addValue("parameterId", parameterId)
                .addValue("adhocName", adhocName)
                .addValue("adhocUnit", adhocUnit)
                .addValue("valueText", valueText)
                .addValue("valueNumeric", valueNumeric)
                .addValue("recordedBy", recordedBy)
                .addValue("recordedAt", Timestamp.from(recordedAt))
                .addValue("clientCapturedAt", clientCapturedAt == null ? null : Timestamp.from(clientCapturedAt))
                .addValue("evidenceObjectKey", evidenceObjectKey)
                .addValue("idempotencyKey", idempotencyKey);
        return jdbcTemplate.update(sql, params) == 1;
    }

    public Optional<LogbookReading> findById(UUID id) {
        List<LogbookReading> rows = jdbcTemplate.query(
                """
                SELECT id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
                       value_text, value_numeric, recorded_by, recorded_at, client_captured_at,
                       evidence_object_key, updated_by, idempotency_key
                  FROM logbook_reading
                 WHERE id = :id
                """,
                Map.of("id", id),
                this::mapReading);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsByEquipmentId(UUID equipmentId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM logbook_reading WHERE equipment_id = :equipmentId)",
                Map.of("equipmentId", equipmentId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public boolean existsByParameterId(UUID parameterId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM logbook_reading WHERE parameter_id = :parameterId)",
                Map.of("parameterId", parameterId),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public long countBySiteId(String siteId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM logbook_reading WHERE site_id = :siteId",
                Map.of("siteId", siteId),
                Long.class);
        return count == null ? 0L : count;
    }

    public long countBySiteIdAndLineId(String siteId, String lineId) {
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM logbook_reading
                 WHERE site_id = :siteId AND line_id = :lineId
                """,
                Map.of("siteId", siteId, "lineId", lineId),
                Long.class);
        return count == null ? 0L : count;
    }

    public List<LogbookReading> findByIdempotencyKeyOrderByRecordedAtAsc(String idempotencyKey) {
        return jdbcTemplate.query(
                """
                SELECT id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
                       value_text, value_numeric, recorded_by, recorded_at, client_captured_at,
                       evidence_object_key, updated_by, idempotency_key
                  FROM logbook_reading
                 WHERE idempotency_key = :idempotencyKey
                 ORDER BY recorded_at ASC
                """,
                Map.of("idempotencyKey", idempotencyKey),
                this::mapReading);
    }

    public long countHistory(
            UUID equipmentId, UUID parameterId, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM logbook_reading r WHERE r.equipment_id = :equipmentId");
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("equipmentId", equipmentId);
        appendHistoryFilters(sql, params, parameterId, from, to);
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count == null ? 0 : count;
    }

    public List<ReadingHistoryItem> findHistory(
            UUID equipmentId,
            String businessId,
            UUID parameterId,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT r.id, r.site_id, r.line_id, r.equipment_id, r.parameter_id,
                       COALESCE(p.name, r.adhoc_name) AS parameter_name,
                       COALESCE(p.unit, r.adhoc_unit) AS unit,
                       p.min_value, p.max_value,
                       (r.parameter_id IS NULL) AS unregistered,
                       r.value_text, r.value_numeric, r.recorded_by, r.recorded_at,
                       r.client_captured_at, r.evidence_object_key, r.updated_by,
                       latest_cr.status AS correction_request_status,
                       rev.verdict AS review_verdict, rev.issues AS review_issues
                  FROM logbook_reading r
                  LEFT JOIN logbook_parameter p ON p.id = r.parameter_id
                  LEFT JOIN logbook_evidence_review rev ON rev.reading_id = r.id
                  LEFT JOIN LATERAL (
                      SELECT cr.status
                        FROM logbook_correction_request cr
                       WHERE cr.reading_id = r.id
                       ORDER BY cr.requested_at DESC, cr.id DESC
                       LIMIT 1
                  ) latest_cr ON TRUE
                 WHERE r.equipment_id = :equipmentId
                """);
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("equipmentId", equipmentId);
        appendHistoryFilters(sql, params, parameterId, from, to);
        sql.append(" ORDER BY r.recorded_at DESC, r.id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        return jdbcTemplate.query(
                sql.toString(),
                params,
                (rs, rowNum) -> mapHistoryItem(rs, businessId));
    }

    public List<ReadingSeriesPoint> findSeriesPoints(
            UUID equipmentId, UUID parameterId, Instant from, Instant to, int limitPlusOne) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT r.id, r.recorded_at, r.value_numeric, r.recorded_by
                  FROM logbook_reading r
                 WHERE r.equipment_id = :equipmentId
                   AND r.parameter_id = :parameterId
                   AND r.value_numeric IS NOT NULL
                """);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("equipmentId", equipmentId)
                .addValue("parameterId", parameterId);
        if (from != null) {
            sql.append(" AND r.recorded_at >= :from");
            params.addValue("from", Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND r.recorded_at <= :to");
            params.addValue("to", Timestamp.from(to));
        }
        sql.append(" ORDER BY r.recorded_at DESC, r.id DESC LIMIT :limit");
        params.addValue("limit", limitPlusOne);
        return jdbcTemplate.query(
                sql.toString(),
                params,
                (rs, rowNum) -> new ReadingSeriesPoint(
                        rs.getObject("id", UUID.class),
                        rs.getTimestamp("recorded_at").toInstant(),
                        rs.getDouble("value_numeric"),
                        rs.getString("recorded_by")));
    }

    public ReadingSeriesStatsSummary findSeriesNumericSummary(
            UUID equipmentId, UUID parameterId, Instant from, Instant to) {
        String sql =
                """
                SELECT COUNT(*)::int AS sample_count,
                       MAX(r.value_numeric) AS max_val,
                       AVG(r.value_numeric) AS avg_val,
                       STDDEV_SAMP(r.value_numeric) AS std_dev
                  FROM logbook_reading r
                 WHERE r.equipment_id = :equipmentId
                   AND r.parameter_id = :parameterId
                   AND r.value_numeric IS NOT NULL
                   AND r.recorded_at >= :from
                   AND r.recorded_at < :to
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("equipmentId", equipmentId)
                .addValue("parameterId", parameterId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        List<ReadingSeriesStatsSummary> rows = jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new ReadingSeriesStatsSummary(
                        rs.getInt("sample_count"),
                        toDouble(rs.getObject("max_val")),
                        toDouble(rs.getObject("avg_val")),
                        toDouble(rs.getObject("std_dev"))));
        return rows.isEmpty() ? new ReadingSeriesStatsSummary(0, null, null, null) : rows.get(0);
    }

    public List<ReadingSeriesStatsBucket> findSeriesNumericBuckets(
            UUID equipmentId, UUID parameterId, Instant from, Instant to, TrendInterval interval) {
        String sql =
                """
                SELECT time_bucket(CAST(:bucketWidth AS interval), r.recorded_at) AS bucket_time,
                       COUNT(*)::int AS sample_count,
                       MAX(r.value_numeric) AS max_val,
                       AVG(r.value_numeric) AS avg_val,
                       STDDEV_SAMP(r.value_numeric) AS std_dev
                  FROM logbook_reading r
                 WHERE r.equipment_id = :equipmentId
                   AND r.parameter_id = :parameterId
                   AND r.value_numeric IS NOT NULL
                   AND r.recorded_at >= :from
                   AND r.recorded_at < :to
                 GROUP BY bucket_time
                 ORDER BY bucket_time ASC
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("equipmentId", equipmentId)
                .addValue("parameterId", parameterId)
                .addValue("bucketWidth", interval.postgresInterval())
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        return jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new ReadingSeriesStatsBucket(
                        rs.getTimestamp("bucket_time").toInstant(),
                        rs.getInt("sample_count"),
                        toDouble(rs.getObject("max_val")),
                        toDouble(rs.getObject("avg_val")),
                        toDouble(rs.getObject("std_dev"))));
    }

    private LogbookReading mapReading(ResultSet rs, int rowNum) throws SQLException {
        return LogbookReading.loaded(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getObject("equipment_id", UUID.class),
                rs.getObject("parameter_id", UUID.class),
                rs.getString("adhoc_name"),
                rs.getString("adhoc_unit"),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("recorded_by"),
                instant(rs, "recorded_at"),
                instant(rs, "client_captured_at"),
                rs.getString("evidence_object_key"),
                rs.getString("updated_by"),
                rs.getString("idempotency_key"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static Double toDouble(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    private static void appendHistoryFilters(
            StringBuilder sql, MapSqlParameterSource params, UUID parameterId, Instant from, Instant to) {
        if (parameterId != null) {
            sql.append(" AND r.parameter_id = :parameterId");
            params.addValue("parameterId", parameterId);
        }
        if (from != null) {
            sql.append(" AND r.recorded_at >= :from");
            params.addValue("from", Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND r.recorded_at <= :to");
            params.addValue("to", Timestamp.from(to));
        }
    }

    private static ReadingHistoryItem mapHistoryItem(ResultSet rs, String businessId) throws SQLException {
        String evidenceKey = rs.getString("evidence_object_key");
        boolean hasEvidence = evidenceKey != null && !evidenceKey.isBlank();
        UUID readingId = rs.getObject("id", UUID.class);
        String evidenceUrl = hasEvidence ? "/api/logbook/readings/" + readingId + "/evidence" : null;
        Timestamp clientCaptured = rs.getTimestamp("client_captured_at");
        String reviewVerdict = rs.getString("review_verdict");
        EvidenceReviewView review = reviewVerdict == null
                ? null
                : new EvidenceReviewView(reviewVerdict, rs.getString("review_issues"));
        return new ReadingHistoryItem(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getObject("equipment_id", UUID.class),
                businessId,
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
                clientCaptured == null ? null : clientCaptured.toInstant(),
                hasEvidence,
                evidenceUrl,
                review,
                rs.getString("updated_by"),
                rs.getString("correction_request_status"));
    }
}
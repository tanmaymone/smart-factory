package com.factory.central.logbook.persistence;

import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CorrectionRequestItem;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookCorrectionJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookCorrectionJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ReadingLockRow> findReadingForShare(UUID readingId) {
        return findReadingLocked(readingId, true);
    }

    public Optional<ReadingLockRow> findReadingForUpdate(UUID readingId) {
        return findReadingLocked(readingId, false);
    }

    private Optional<ReadingLockRow> findReadingLocked(UUID readingId, boolean share) {
        String lock = share ? "FOR SHARE" : "FOR UPDATE";
        String sql =
                """
                SELECT id, site_id, line_id, equipment_id, parameter_id,
                       adhoc_name, adhoc_unit,
                       value_text, value_numeric, recorded_by, recorded_at, evidence_object_key
                  FROM logbook_reading
                 WHERE id = :readingId
                """
                + " " + lock;
        List<ReadingLockRow> rows =
                jdbcTemplate.query(sql, Map.of("readingId", readingId), LogbookCorrectionJdbcRepository::mapReading);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public void enableReadingCorrectionFlag() {
        jdbcTemplate.query(
                "SELECT set_config('stationshift.reading_correction', 'on', true)", Map.of(), rs -> null);
    }

    public int insertRequest(
            UUID id,
            UUID readingId,
            String siteId,
            String lineId,
            String action,
            String proposedValueText,
            Double proposedValueNumeric,
            String reason,
            String requestedBy,
            Instant requestedAt) {
        String sql =
                """
                INSERT INTO logbook_correction_request (
                    id, reading_id, site_id, line_id, action,
                    proposed_value_text, proposed_value_numeric, reason,
                    requested_by, requested_at, status
                ) VALUES (
                    :id, :readingId, :siteId, :lineId, :action,
                    :proposedValueText, :proposedValueNumeric, :reason,
                    :requestedBy, :requestedAt, 'PENDING'
                )
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("readingId", readingId)
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("action", action)
                .addValue("proposedValueText", proposedValueText)
                .addValue("proposedValueNumeric", proposedValueNumeric)
                .addValue("reason", reason)
                .addValue("requestedBy", requestedBy)
                .addValue("requestedAt", Timestamp.from(requestedAt));
        return jdbcTemplate.update(sql, params);
    }

    public Optional<CorrectionRequestRow> findRequestById(UUID id) {
        String sql =
                """
                SELECT id, reading_id, site_id, line_id, action, proposed_value_text, proposed_value_numeric,
                       reason, requested_by, requested_at, status, reviewed_by, reviewed_at, review_note
                  FROM logbook_correction_request
                 WHERE id = :id
                """;
        List<CorrectionRequestRow> rows =
                jdbcTemplate.query(sql, Map.of("id", id), LogbookCorrectionJdbcRepository::mapRequest);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsRequestById(UUID id) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM logbook_correction_request WHERE id = :id", Map.of("id", id), Long.class);
        return count != null && count > 0;
    }

    public int casTransition(
            UUID id, String targetStatus, String reviewedBy, Instant reviewedAt, String reviewNote) {
        String sql =
                """
                UPDATE logbook_correction_request
                   SET status = :targetStatus,
                       reviewed_by = :reviewedBy,
                       reviewed_at = :reviewedAt,
                       review_note = :reviewNote
                 WHERE id = :id
                   AND status = 'PENDING'
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("targetStatus", targetStatus)
                .addValue("reviewedBy", reviewedBy)
                .addValue("reviewedAt", Timestamp.from(reviewedAt))
                .addValue("reviewNote", reviewNote);
        return jdbcTemplate.update(sql, params);
    }

    public int insertCorrectionSnapshot(
            UUID id,
            UUID readingId,
            String action,
            UUID requestId,
            UUID equipmentId,
            UUID parameterId,
            String adhocName,
            String adhocUnit,
            String recordedBy,
            Instant recordedAt,
            String priorValueText,
            Double priorValueNumeric,
            String newValueText,
            Double newValueNumeric,
            String evidenceObjectKey,
            String correctedBy,
            Instant correctedAt) {
        String sql =
                """
                INSERT INTO logbook_reading_correction (
                    id, reading_id, action, request_id, equipment_id, parameter_id,
                    adhoc_name, adhoc_unit,
                    recorded_by, recorded_at, prior_value_text, prior_value_numeric,
                    new_value_text, new_value_numeric, evidence_object_key,
                    corrected_by, corrected_at
                ) VALUES (
                    :id, :readingId, :action, :requestId, :equipmentId, :parameterId,
                    :adhocName, :adhocUnit,
                    :recordedBy, :recordedAt, :priorValueText, :priorValueNumeric,
                    :newValueText, :newValueNumeric, :evidenceObjectKey,
                    :correctedBy, :correctedAt
                )
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("readingId", readingId)
                .addValue("action", action)
                .addValue("requestId", requestId)
                .addValue("equipmentId", equipmentId)
                .addValue("parameterId", parameterId)
                .addValue("adhocName", adhocName)
                .addValue("adhocUnit", adhocUnit)
                .addValue("recordedBy", recordedBy)
                .addValue("recordedAt", Timestamp.from(recordedAt))
                .addValue("priorValueText", priorValueText)
                .addValue("priorValueNumeric", priorValueNumeric)
                .addValue("newValueText", newValueText)
                .addValue("newValueNumeric", newValueNumeric)
                .addValue("evidenceObjectKey", evidenceObjectKey)
                .addValue("correctedBy", correctedBy)
                .addValue("correctedAt", Timestamp.from(correctedAt));
        return jdbcTemplate.update(sql, params);
    }

    public int updateReadingValue(UUID readingId, String valueText, Double valueNumeric, String updatedBy) {
        String sql =
                """
                UPDATE logbook_reading
                   SET value_text = :valueText,
                       value_numeric = :valueNumeric,
                       updated_by = :updatedBy
                 WHERE id = :readingId
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("readingId", readingId)
                .addValue("valueText", valueText)
                .addValue("valueNumeric", valueNumeric)
                .addValue("updatedBy", updatedBy);
        return jdbcTemplate.update(sql, params);
    }

    public int deleteReading(UUID readingId) {
        return jdbcTemplate.update(
                "DELETE FROM logbook_reading WHERE id = :readingId", Map.of("readingId", readingId));
    }

    public Optional<String> findLatestCorrectionEvidenceKey(UUID readingId) {
        String sql =
                """
                SELECT evidence_object_key
                  FROM logbook_reading_correction
                 WHERE reading_id = :readingId
                   AND evidence_object_key IS NOT NULL
                 ORDER BY corrected_at DESC, id DESC
                 LIMIT 1
                """;
        List<String> keys = jdbcTemplate.query(
                sql, Map.of("readingId", readingId), (rs, rowNum) -> rs.getString("evidence_object_key"));
        return keys.isEmpty() ? Optional.empty() : Optional.ofNullable(keys.getFirst());
    }

    public boolean supervisorAssigned(String supervisorActorId, String operatorActorId, String siteId) {
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(1) FROM logbook_operator_supervisor
                 WHERE supervisor_actor_id = :supervisorId
                   AND operator_actor_id = :operatorId
                   AND site_id = :siteId
                """,
                Map.of(
                        "supervisorId", supervisorActorId,
                        "operatorId", operatorActorId,
                        "siteId", siteId),
                Long.class);
        return count != null && count > 0;
    }

    public long countAdminQueue(String status, String siteId, String lineId) {
        StringBuilder sql =
                new StringBuilder("SELECT COUNT(1) FROM logbook_correction_request req WHERE req.status = :status");
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("status", status);
        appendQueueFilters(sql, params, siteId, lineId);
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count == null ? 0 : count;
    }

    public Optional<CorrectionRequestItem> findAdminQueueItemById(UUID requestId) {
        String sql =
                """
                SELECT req.id, req.reading_id, req.site_id, req.line_id, req.action, req.status,
                       req.proposed_value_text, req.proposed_value_numeric, req.reason,
                       req.requested_by, req.requested_at, req.reviewed_by, req.reviewed_at, req.review_note,
                       COALESCE(r.equipment_id, c.equipment_id) AS equipment_id,
                       e.business_id AS equipment_business_id,
                       COALESCE(r.parameter_id, c.parameter_id) AS parameter_id,
                       COALESCE(p.name, r.adhoc_name, c.adhoc_name) AS parameter_name,
                       COALESCE(p.unit, r.adhoc_unit, c.adhoc_unit) AS unit,
                       (COALESCE(r.parameter_id, c.parameter_id) IS NULL) AS unregistered,
                       p.min_value, p.max_value,
                       COALESCE(c.prior_value_text, r.value_text) AS prior_value_text,
                       COALESCE(c.prior_value_numeric, r.value_numeric) AS prior_value_numeric,
                       c.new_value_text, c.new_value_numeric,
                       COALESCE(r.recorded_by, c.recorded_by) AS recorded_by,
                       COALESCE(r.recorded_at, c.recorded_at) AS recorded_at,
                       COALESCE(r.evidence_object_key, c.evidence_object_key) AS evidence_object_key,
                       c.id AS correction_record_id,
                       rev.verdict AS review_verdict, rev.issues AS review_issues
                  FROM logbook_correction_request req
                  LEFT JOIN logbook_reading r ON r.id = req.reading_id
                  LEFT JOIN logbook_reading_correction c ON c.request_id = req.id
                  LEFT JOIN logbook_equipment e ON e.id = COALESCE(r.equipment_id, c.equipment_id)
                  LEFT JOIN logbook_parameter p ON p.id = COALESCE(r.parameter_id, c.parameter_id)
                  LEFT JOIN logbook_evidence_review rev ON rev.reading_id = req.reading_id
                 WHERE req.id = :requestId
                """;
        List<CorrectionRequestItem> rows =
                jdbcTemplate.query(sql, Map.of("requestId", requestId), LogbookCorrectionJdbcRepository::mapQueueItem);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<CorrectionRequestItem> findAdminQueue(
            String status, String siteId, String lineId, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT req.id, req.reading_id, req.site_id, req.line_id, req.action, req.status,
                       req.proposed_value_text, req.proposed_value_numeric, req.reason,
                       req.requested_by, req.requested_at, req.reviewed_by, req.reviewed_at, req.review_note,
                       COALESCE(r.equipment_id, c.equipment_id) AS equipment_id,
                       e.business_id AS equipment_business_id,
                       COALESCE(r.parameter_id, c.parameter_id) AS parameter_id,
                       COALESCE(p.name, r.adhoc_name, c.adhoc_name) AS parameter_name,
                       COALESCE(p.unit, r.adhoc_unit, c.adhoc_unit) AS unit,
                       (COALESCE(r.parameter_id, c.parameter_id) IS NULL) AS unregistered,
                       p.min_value, p.max_value,
                       COALESCE(c.prior_value_text, r.value_text) AS prior_value_text,
                       COALESCE(c.prior_value_numeric, r.value_numeric) AS prior_value_numeric,
                       c.new_value_text, c.new_value_numeric,
                       COALESCE(r.recorded_by, c.recorded_by) AS recorded_by,
                       COALESCE(r.recorded_at, c.recorded_at) AS recorded_at,
                       COALESCE(r.evidence_object_key, c.evidence_object_key) AS evidence_object_key,
                       c.id AS correction_record_id,
                       rev.verdict AS review_verdict, rev.issues AS review_issues
                  FROM logbook_correction_request req
                  LEFT JOIN logbook_reading r ON r.id = req.reading_id
                  LEFT JOIN logbook_reading_correction c ON c.request_id = req.id
                  LEFT JOIN logbook_equipment e ON e.id = COALESCE(r.equipment_id, c.equipment_id)
                  LEFT JOIN logbook_parameter p ON p.id = COALESCE(r.parameter_id, c.parameter_id)
                  LEFT JOIN logbook_evidence_review rev ON rev.reading_id = req.reading_id
                 WHERE req.status = :status
                """);
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("status", status);
        appendQueueFilters(sql, params, siteId, lineId);
        sql.append(" ORDER BY req.requested_at DESC, req.id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        return jdbcTemplate.query(sql.toString(), params, LogbookCorrectionJdbcRepository::mapQueueItem);
    }

    private static void appendQueueFilters(
            StringBuilder sql, MapSqlParameterSource params, String siteId, String lineId) {
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND req.site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND req.line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
    }

    private static ReadingLockRow mapReading(ResultSet rs, int rowNum) throws SQLException {
        return new ReadingLockRow(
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
                rs.getTimestamp("recorded_at").toInstant(),
                rs.getString("evidence_object_key"));
    }

    private static CorrectionRequestRow mapRequest(ResultSet rs, int rowNum) throws SQLException {
        Timestamp reviewedAt = rs.getTimestamp("reviewed_at");
        return new CorrectionRequestRow(
                rs.getObject("id", UUID.class),
                rs.getObject("reading_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("action"),
                rs.getString("proposed_value_text"),
                (Double) rs.getObject("proposed_value_numeric"),
                rs.getString("reason"),
                rs.getString("requested_by"),
                rs.getTimestamp("requested_at").toInstant(),
                rs.getString("status"),
                rs.getString("reviewed_by"),
                reviewedAt == null ? null : reviewedAt.toInstant(),
                rs.getString("review_note"));
    }

    private static CorrectionRequestItem mapQueueItem(ResultSet rs, int rowNum) throws SQLException {
        String evidenceKey = rs.getString("evidence_object_key");
        boolean hasEvidence = evidenceKey != null && !evidenceKey.isBlank();
        UUID readingId = rs.getObject("reading_id", UUID.class);
        String evidenceUrl = hasEvidence ? "/api/logbook/readings/" + readingId + "/evidence" : null;
        Timestamp recordedAt = rs.getTimestamp("recorded_at");
        Timestamp reviewedAt = rs.getTimestamp("reviewed_at");
        String reviewVerdict = rs.getString("review_verdict");
        EvidenceReviewView evidenceReview = reviewVerdict == null
                ? null
                : new EvidenceReviewView(reviewVerdict, rs.getString("review_issues"));
        return new CorrectionRequestItem(
                rs.getObject("id", UUID.class),
                readingId,
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getObject("equipment_id", UUID.class),
                rs.getString("equipment_business_id"),
                rs.getObject("parameter_id", UUID.class),
                rs.getString("parameter_name"),
                rs.getString("unit"),
                rs.getBoolean("unregistered"),
                (Double) rs.getObject("min_value"),
                (Double) rs.getObject("max_value"),
                rs.getString("action"),
                rs.getString("status"),
                rs.getString("prior_value_text"),
                (Double) rs.getObject("prior_value_numeric"),
                rs.getString("proposed_value_text"),
                (Double) rs.getObject("proposed_value_numeric"),
                rs.getString("new_value_text"),
                (Double) rs.getObject("new_value_numeric"),
                rs.getString("reason"),
                rs.getString("recorded_by"),
                recordedAt == null ? null : recordedAt.toInstant(),
                hasEvidence,
                evidenceUrl,
                evidenceReview,
                rs.getString("requested_by"),
                rs.getTimestamp("requested_at").toInstant(),
                rs.getString("reviewed_by"),
                reviewedAt == null ? null : reviewedAt.toInstant(),
                rs.getString("review_note"),
                rs.getObject("correction_record_id", UUID.class));
    }

    public record ReadingLockRow(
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
            String evidenceObjectKey) {}

    public record CorrectionRequestRow(
            UUID id,
            UUID readingId,
            String siteId,
            String lineId,
            String action,
            String proposedValueText,
            Double proposedValueNumeric,
            String reason,
            String requestedBy,
            Instant requestedAt,
            String status,
            String reviewedBy,
            Instant reviewedAt,
            String reviewNote) {}
}
package com.factory.central.logbook.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookShiftTimelineJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookShiftTimelineJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long countReadingsAndCorrections(String siteId, String lineId, Instant from, Instant to) {
        String sql =
                """
                SELECT
                  (SELECT COUNT(1) FROM logbook_reading r
                    WHERE r.site_id = :siteId
                      AND (:lineId IS NULL OR r.line_id = :lineId)
                      AND r.recorded_at >= :from AND r.recorded_at <= :to)
                + (SELECT COUNT(1) FROM logbook_reading_correction c
                    JOIN logbook_equipment e ON e.id = c.equipment_id
                   WHERE e.site_id = :siteId
                     AND (:lineId IS NULL OR e.line_id = :lineId)
                     AND c.corrected_at >= :from AND c.corrected_at <= :to)
                """;
        Long count = jdbcTemplate.queryForObject(sql, scopeParams(siteId, lineId, from, to), Long.class);
        return count == null ? 0L : count;
    }

    public List<LogbookTimelineRow> findReadingsAndCorrections(
            String siteId, String lineId, Instant from, Instant to, int limit) {
        String sql =
                """
                SELECT * FROM (
                  SELECT r.id AS event_id,
                         1 AS event_type_rank,
                         r.recorded_at AS occurred_at,
                         r.site_id, r.line_id,
                         r.recorded_by AS actor_id,
                         e.business_id AS equipment_business_id,
                         a.name AS area_name,
                         COALESCE(p.name, r.adhoc_name) AS parameter_name,
                         COALESCE(p.unit, r.adhoc_unit) AS parameter_unit,
                         r.id AS reading_id,
                         NULL::uuid AS correction_id,
                         r.equipment_id, r.parameter_id,
                         r.value_text, r.value_numeric,
                         r.evidence_object_key, r.updated_by,
                         NULL::varchar AS correction_action,
                         NULL::uuid AS request_id,
                         NULL::varchar AS prior_value_text,
                         NULL::double precision AS prior_value_numeric,
                         NULL::varchar AS new_value_text,
                         NULL::double precision AS new_value_numeric,
                         NULL::timestamptz AS original_recorded_at,
                         NULL::varchar AS original_recorded_by,
                         NULL::varchar AS reason,
                         NULL::varchar AS review_note,
                         NULL::varchar AS requested_by
                    FROM logbook_reading r
                    JOIN logbook_equipment e ON e.id = r.equipment_id
                    LEFT JOIN logbook_parameter p ON p.id = r.parameter_id
                    LEFT JOIN logbook_area a ON a.id = e.area_id
                   WHERE r.site_id = :siteId
                     AND (:lineId IS NULL OR r.line_id = :lineId)
                     AND r.recorded_at >= :from AND r.recorded_at <= :to
                  UNION ALL
                  SELECT c.id AS event_id,
                         2 AS event_type_rank,
                         c.corrected_at AS occurred_at,
                         e.site_id, e.line_id,
                         c.corrected_by AS actor_id,
                         e.business_id AS equipment_business_id,
                         a.name AS area_name,
                         COALESCE(p.name, c.adhoc_name) AS parameter_name,
                         COALESCE(p.unit, c.adhoc_unit) AS parameter_unit,
                         c.reading_id,
                         c.id AS correction_id,
                         c.equipment_id, c.parameter_id,
                         c.new_value_text, c.new_value_numeric,
                         c.evidence_object_key, NULL AS updated_by,
                         c.action AS correction_action,
                         c.request_id,
                         c.prior_value_text, c.prior_value_numeric,
                         c.new_value_text, c.new_value_numeric,
                         c.recorded_at AS original_recorded_at,
                         c.recorded_by AS original_recorded_by,
                         req.reason, req.review_note, req.requested_by
                    FROM logbook_reading_correction c
                    JOIN logbook_equipment e ON e.id = c.equipment_id
                    LEFT JOIN logbook_parameter p ON p.id = c.parameter_id
                    LEFT JOIN logbook_area a ON a.id = e.area_id
                    LEFT JOIN logbook_correction_request req ON req.id = c.request_id
                   WHERE e.site_id = :siteId
                     AND (:lineId IS NULL OR e.line_id = :lineId)
                     AND c.corrected_at >= :from AND c.corrected_at <= :to
                ) merged
                ORDER BY occurred_at DESC, event_type_rank ASC, event_id DESC
                LIMIT :limit
                """;
        MapSqlParameterSource params = scopeParams(siteId, lineId, from, to);
        params.addValue("limit", limit);
        return jdbcTemplate.query(sql, params, LogbookShiftTimelineJdbcRepository::mapRow);
    }

    private static MapSqlParameterSource scopeParams(String siteId, String lineId, Instant from, Instant to) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        if (lineId == null || lineId.isBlank()) {
            params.addValue("lineId", null, Types.VARCHAR);
        } else {
            params.addValue("lineId", lineId.trim(), Types.VARCHAR);
        }
        return params;
    }

    private static LogbookTimelineRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new LogbookTimelineRow(
                rs.getObject("event_id", UUID.class),
                rs.getInt("event_type_rank"),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("actor_id"),
                rs.getString("equipment_business_id"),
                rs.getString("area_name"),
                rs.getString("parameter_name"),
                rs.getString("parameter_unit"),
                rs.getObject("reading_id", UUID.class),
                rs.getObject("correction_id", UUID.class),
                rs.getObject("equipment_id", UUID.class),
                rs.getObject("parameter_id", UUID.class),
                rs.getString("value_text"),
                (Double) rs.getObject("value_numeric"),
                rs.getString("evidence_object_key"),
                rs.getString("updated_by"),
                rs.getString("correction_action"),
                rs.getObject("request_id", UUID.class),
                rs.getString("prior_value_text"),
                (Double) rs.getObject("prior_value_numeric"),
                rs.getString("new_value_text"),
                (Double) rs.getObject("new_value_numeric"),
                rs.getTimestamp("original_recorded_at") == null
                        ? null
                        : rs.getTimestamp("original_recorded_at").toInstant(),
                rs.getString("original_recorded_by"),
                rs.getString("reason"),
                rs.getString("review_note"),
                rs.getString("requested_by"));
    }

    public record LogbookTimelineRow(
            UUID eventId,
            int eventTypeRank,
            Instant occurredAt,
            String siteId,
            String lineId,
            String actorId,
            String equipmentBusinessId,
            String areaName,
            String parameterName,
            String parameterUnit,
            UUID readingId,
            UUID correctionId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
            String evidenceObjectKey,
            String updatedBy,
            String correctionAction,
            UUID requestId,
            String priorValueText,
            Double priorValueNumeric,
            String newValueText,
            Double newValueNumeric,
            Instant originalRecordedAt,
            String originalRecordedBy,
            String reason,
            String reviewNote,
            String requestedBy) {}
}
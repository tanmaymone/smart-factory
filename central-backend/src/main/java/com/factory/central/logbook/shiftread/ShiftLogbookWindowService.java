package com.factory.central.logbook.shiftread;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShiftLogbookWindowService implements ShiftLogbookWindowPort {

    private final NamedParameterJdbcTemplate jdbc;

    public ShiftLogbookWindowService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftLogbookReadingRow> findReadings(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRows) {
        int limit = Math.max(1, Math.min(maxRows, 500));
        String sql =
                """
                SELECT r.id, r.equipment_id, e.business_id AS equipment_business_id,
                       r.parameter_id, r.adhoc_name, r.adhoc_unit,
                       COALESCE(p.name, r.adhoc_name) AS name,
                       COALESCE(p.unit, r.adhoc_unit) AS unit,
                       r.value_text, r.value_numeric, p.discrepancy_delta, tm.tag_code AS linked_tag_code,
                       r.recorded_at
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  LEFT JOIN logbook_parameter p ON p.id = r.parameter_id
                  LEFT JOIN tag_mappings tm ON tm.id = p.linked_tag_id
                 WHERE r.site_id = :siteId AND r.line_id = :lineId
                   AND r.recorded_at >= :from AND r.recorded_at < :to
                 ORDER BY r.recorded_at DESC, r.id DESC
                 LIMIT :limit
                """;
        return jdbc.query(sql, scope(from, toExclusive, siteId, lineId, limit), (rs, row) -> {
            UUID parameterId = rs.getObject("parameter_id", UUID.class);
            return new ShiftLogbookReadingRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("equipment_id", UUID.class),
                    rs.getString("equipment_business_id"),
                    parameterId,
                    parameterId == null,
                    rs.getString("name"),
                    rs.getString("unit"),
                    rs.getString("value_text"),
                    rs.getObject("value_numeric", Double.class),
                    rs.getObject("discrepancy_delta", Double.class),
                    rs.getString("linked_tag_code"),
                    rs.getTimestamp("recorded_at").toInstant());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftLogbookCorrectionRow> findCorrections(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRows) {
        int limit = Math.max(1, Math.min(maxRows, 500));
        String sql =
                """
                SELECT c.id, c.reading_id, c.action, c.parameter_id, c.adhoc_name, c.adhoc_unit,
                       COALESCE(p.name, c.adhoc_name) AS name,
                       COALESCE(p.unit, c.adhoc_unit) AS unit,
                       c.corrected_at
                  FROM logbook_reading_correction c
                  JOIN logbook_equipment e ON e.id = c.equipment_id
                  LEFT JOIN logbook_parameter p ON p.id = c.parameter_id
                 WHERE e.site_id = :siteId AND e.line_id = :lineId
                   AND c.corrected_at >= :from AND c.corrected_at < :to
                 ORDER BY c.corrected_at DESC, c.id DESC
                 LIMIT :limit
                """;
        return jdbc.query(sql, scope(from, toExclusive, siteId, lineId, limit), (rs, row) -> {
            UUID parameterId = rs.getObject("parameter_id", UUID.class);
            return new ShiftLogbookCorrectionRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("reading_id", UUID.class),
                    rs.getString("action"),
                    parameterId,
                    parameterId == null,
                    rs.getString("name"),
                    rs.getString("unit"),
                    rs.getTimestamp("corrected_at").toInstant());
        });
    }

    private static MapSqlParameterSource scope(
            Instant from, Instant toExclusive, String siteId, String lineId, int limit) {
        return new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("limit", limit);
    }
}
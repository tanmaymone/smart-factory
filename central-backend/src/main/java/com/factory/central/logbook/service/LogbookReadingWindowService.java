package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookReadingWindowPort;
import com.factory.central.logbook.LogbookReadingWindowPort.LogbookReadingSnapshotRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookReadingWindowService implements LogbookReadingWindowPort {

    private final NamedParameterJdbcTemplate jdbc;

    public LogbookReadingWindowService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LogbookReadingSnapshotRow> findInWindow(
            String siteId, String lineId, Instant from, Instant toInclusive, int maxRows) {
        int cap = Math.max(1, Math.min(maxRows, 500));
        String sql =
                """
                SELECT r.id, r.equipment_id, e.business_id AS equipment_business_id,
                       r.parameter_id, p.name AS parameter_name, p.unit,
                       tm.tag_code AS linked_tag_code,
                       r.value_text, r.value_numeric, p.min_value, p.max_value, r.recorded_at
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  JOIN logbook_parameter p ON p.id = r.parameter_id
                  LEFT JOIN tag_mappings tm ON tm.id = p.linked_tag_id
                 WHERE r.site_id = :siteId AND r.line_id = :lineId
                   AND r.recorded_at >= :from AND r.recorded_at <= :to
                 ORDER BY r.recorded_at ASC, r.id ASC
                 LIMIT :limit
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toInclusive))
                .addValue("limit", cap);
        return jdbc.query(
                sql,
                params,
                (rs, row) -> new LogbookReadingSnapshotRow(
                        rs.getObject("id", java.util.UUID.class),
                        rs.getObject("equipment_id", java.util.UUID.class),
                        rs.getString("equipment_business_id"),
                        rs.getObject("parameter_id", java.util.UUID.class),
                        rs.getString("parameter_name"),
                        rs.getString("unit"),
                        rs.getString("linked_tag_code"),
                        rs.getString("value_text"),
                        (Double) rs.getObject("value_numeric"),
                        (Double) rs.getObject("min_value"),
                        (Double) rs.getObject("max_value"),
                        rs.getTimestamp("recorded_at").toInstant()));
    }
}
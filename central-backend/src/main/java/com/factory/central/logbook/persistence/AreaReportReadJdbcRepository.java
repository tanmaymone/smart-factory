package com.factory.central.logbook.persistence;

import com.factory.central.logbook.read.AreaReportReadPort.CatalogParamRef;
import com.factory.central.logbook.read.AreaReportReadPort.LinkedTagRef;
import com.factory.central.logbook.read.AreaReportReadPort.ManualReadingRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AreaReportReadJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public AreaReportReadJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<LinkedTagRef> linkedTags(String siteId, String lineId) {
        String sql =
                """
                SELECT DISTINCT ON (tm.tag_code)
                       tm.id AS tag_id, tm.tag_code, tm.lifecycle, tm.data_type, tm.unit
                  FROM logbook_parameter lp
                  JOIN logbook_equipment e ON e.id = lp.equipment_id
                  JOIN tag_mappings tm ON tm.id = lp.linked_tag_id
                 WHERE e.site_id = :siteId AND e.line_id = :lineId
                   AND e.active = TRUE AND lp.active = TRUE AND lp.linked_tag_id IS NOT NULL
                   AND tm.site_id = :siteId AND tm.line_id = :lineId
                 ORDER BY tm.tag_code, tm.tag_code ASC
                """;
        return jdbc.query(
                sql,
                scopeParams(siteId, lineId),
                (rs, rowNum) -> new LinkedTagRef(
                        (UUID) rs.getObject("tag_id"),
                        rs.getString("tag_code"),
                        rs.getString("lifecycle"),
                        rs.getString("data_type"),
                        rs.getString("unit")));
    }

    public List<CatalogParamRef> activeCatalogParams(String siteId, String lineId) {
        String sql =
                """
                SELECT lp.id AS parameter_id, lp.name, lp.unit, e.id AS equipment_id, e.business_id
                  FROM logbook_parameter lp
                  JOIN logbook_equipment e ON e.id = lp.equipment_id
                 WHERE e.site_id = :siteId AND e.line_id = :lineId
                   AND e.active = TRUE AND lp.active = TRUE
                 ORDER BY lp.name ASC, e.business_id ASC
                """;
        return jdbc.query(
                sql,
                scopeParams(siteId, lineId),
                (rs, rowNum) -> new CatalogParamRef(
                        (UUID) rs.getObject("parameter_id"),
                        rs.getString("name"),
                        rs.getString("unit"),
                        (UUID) rs.getObject("equipment_id"),
                        rs.getString("business_id")));
    }

    public int countManualRows(String siteId, String lineId, Instant from, Instant to, int limit) {
        String sql =
                """
                SELECT COUNT(*) FROM (
                    SELECT 1
                      FROM logbook_reading r
                      JOIN logbook_equipment e ON e.id = r.equipment_id
                     WHERE r.site_id = :siteId AND r.line_id = :lineId
                       AND r.recorded_at >= :from AND r.recorded_at < :to
                     LIMIT :limit
                ) t
                """;
        Integer count = jdbc.queryForObject(
                sql,
                scopeTimeParams(siteId, lineId, from, to).addValue("limit", limit),
                Integer.class);
        return count == null ? 0 : count;
    }

    public List<ManualReadingRow> readManualPage(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            Instant cursorRecordedAt,
            UUID cursorId,
            int pageSize) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT r.id, r.parameter_id, lp.name AS parameter_name, lp.unit AS parameter_unit,
                       r.adhoc_name, r.adhoc_unit, r.value_text, r.value_numeric,
                       r.recorded_at, r.recorded_by, e.business_id
                  FROM logbook_reading r
                  JOIN logbook_equipment e ON e.id = r.equipment_id
                  LEFT JOIN logbook_parameter lp ON lp.id = r.parameter_id
                 WHERE r.site_id = :siteId AND r.line_id = :lineId
                   AND r.recorded_at >= :from AND r.recorded_at < :to
                """);
        MapSqlParameterSource params = scopeTimeParams(siteId, lineId, from, to);
        if (cursorRecordedAt != null && cursorId != null) {
            sql.append(" AND (r.recorded_at, r.id) > (:cursorRecordedAt, :cursorId)");
            params.addValue("cursorRecordedAt", Timestamp.from(cursorRecordedAt));
            params.addValue("cursorId", cursorId);
        }
        sql.append(" ORDER BY r.recorded_at ASC, r.id ASC LIMIT :pageSize");
        params.addValue("pageSize", pageSize);
        return jdbc.query(sql.toString(), params, (rs, rowNum) -> {
            double num = rs.getDouble("value_numeric");
            Double valueNumeric = rs.wasNull() ? null : num;
            Timestamp ts = rs.getTimestamp("recorded_at");
            UUID paramId = (UUID) rs.getObject("parameter_id");
            return new ManualReadingRow(
                    (UUID) rs.getObject("id"),
                    paramId,
                    rs.getString("parameter_name"),
                    rs.getString("parameter_unit"),
                    rs.getString("adhoc_name"),
                    rs.getString("adhoc_unit"),
                    rs.getString("value_text"),
                    valueNumeric,
                    ts.toInstant(),
                    rs.getString("recorded_by"),
                    rs.getString("business_id"));
        });
    }

    private static MapSqlParameterSource scopeParams(String siteId, String lineId) {
        return new MapSqlParameterSource().addValue("siteId", siteId).addValue("lineId", lineId);
    }

    private static MapSqlParameterSource scopeTimeParams(String siteId, String lineId, Instant from, Instant to) {
        return scopeParams(siteId, lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
    }
}
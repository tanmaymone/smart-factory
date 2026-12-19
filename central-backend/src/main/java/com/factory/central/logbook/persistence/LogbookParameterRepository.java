package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookParameter;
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
public class LogbookParameterRepository {

    private static final String COLUMNS =
            """
            id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
            discrepancy_delta, created_at, updated_at
            """;

    private final JdbcTemplate jdbc;

    public LogbookParameterRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LogbookParameter> findById(UUID id) {
        List<LogbookParameter> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM logbook_parameter WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<LogbookParameter> findByEquipmentIdAndName(UUID equipmentId, String name) {
        List<LogbookParameter> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_parameter WHERE equipment_id = ? AND name = ?",
                this::mapRow,
                equipmentId,
                name);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<LogbookParameter> findByEquipmentIdOrderByNameAsc(UUID equipmentId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_parameter WHERE equipment_id = ? ORDER BY name ASC",
                this::mapRow,
                equipmentId);
    }

    public List<LogbookParameter> findByEquipmentIdAndActiveTrueOrderByNameAsc(UUID equipmentId) {
        return jdbc.query(
                """
                SELECT %s FROM logbook_parameter
                 WHERE equipment_id = ? AND active = true
                 ORDER BY name ASC
                """
                        .formatted(COLUMNS),
                this::mapRow,
                equipmentId);
    }

    public List<Object[]> countLinkedTagsOnLine(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT p.linked_tag_id, COUNT(p)
                  FROM logbook_parameter p, logbook_equipment e
                 WHERE p.equipment_id = e.id
                   AND e.site_id = ?
                   AND e.line_id = ?
                   AND p.linked_tag_id IS NOT NULL
                 GROUP BY p.linked_tag_id
                """,
                (rs, rowNum) -> new Object[] {(UUID) rs.getObject(1), rs.getLong(2)},
                siteId,
                lineId);
    }

    public LogbookParameter insert(LogbookParameter parameter) {
        jdbc.update(
                """
                INSERT INTO logbook_parameter (
                    id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
                    discrepancy_delta, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> bind(ps, parameter));
        return parameter;
    }

    public LogbookParameter upsertImport(LogbookParameter parameter) {
        List<LogbookParameter> rows = jdbc.query(
                """
                INSERT INTO logbook_parameter (
                    id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
                    discrepancy_delta, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (equipment_id, name)
                DO UPDATE SET unit = EXCLUDED.unit,
                              min_value = EXCLUDED.min_value,
                              max_value = EXCLUDED.max_value,
                              updated_at = EXCLUDED.updated_at
                RETURNING id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
                          discrepancy_delta, created_at, updated_at
                """,
                ps -> bind(ps, parameter),
                this::mapRow);
        return rows.getFirst();
    }

    public LogbookParameter upsertFromActiveTags(LogbookParameter parameter) {
        List<LogbookParameter> rows = jdbc.query(
                """
                INSERT INTO logbook_parameter (
                    id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
                    discrepancy_delta, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (equipment_id, name)
                DO UPDATE SET unit = EXCLUDED.unit,
                              min_value = EXCLUDED.min_value,
                              max_value = EXCLUDED.max_value,
                              active = true,
                              linked_tag_id = EXCLUDED.linked_tag_id,
                              discrepancy_delta = COALESCE(EXCLUDED.discrepancy_delta, logbook_parameter.discrepancy_delta),
                              updated_at = EXCLUDED.updated_at
                RETURNING id, equipment_id, name, unit, min_value, max_value, active, linked_tag_id,
                          discrepancy_delta, created_at, updated_at
                """,
                ps -> bind(ps, parameter),
                this::mapRow);
        return rows.getFirst();
    }

    public int update(LogbookParameter parameter) {
        return jdbc.update(
                """
                UPDATE logbook_parameter
                   SET unit = ?, min_value = ?, max_value = ?, active = ?, linked_tag_id = ?,
                       discrepancy_delta = ?, updated_at = ?
                 WHERE id = ?
                """,
                ps -> {
                    setNullableString(ps, 1, parameter.getUnit());
                    setNullableDouble(ps, 2, parameter.getMinValue());
                    setNullableDouble(ps, 3, parameter.getMaxValue());
                    ps.setBoolean(4, parameter.isActive());
                    if (parameter.getLinkedTagId() == null) {
                        ps.setNull(5, Types.OTHER);
                    } else {
                        ps.setObject(5, parameter.getLinkedTagId());
                    }
                    setNullableDouble(ps, 6, parameter.getDiscrepancyDelta());
                    ps.setObject(7, timestamptz(parameter.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    ps.setObject(8, parameter.getId());
                });
    }

    public LogbookParameter save(LogbookParameter parameter) {
        if (findById(parameter.getId()).isPresent()) {
            update(parameter);
        } else {
            insert(parameter);
        }
        return parameter;
    }

    public void delete(LogbookParameter parameter) {
        jdbc.update("DELETE FROM logbook_parameter WHERE id = ?", parameter.getId());
    }

    public void deleteByEquipmentId(UUID equipmentId) {
        jdbc.update("DELETE FROM logbook_parameter WHERE equipment_id = ?", equipmentId);
    }

    private void bind(java.sql.PreparedStatement ps, LogbookParameter parameter) throws SQLException {
        ps.setObject(1, parameter.getId());
        ps.setObject(2, parameter.getEquipmentId());
        ps.setString(3, parameter.getName());
        setNullableString(ps, 4, parameter.getUnit());
        setNullableDouble(ps, 5, parameter.getMinValue());
        setNullableDouble(ps, 6, parameter.getMaxValue());
        ps.setBoolean(7, parameter.isActive());
        if (parameter.getLinkedTagId() == null) {
            ps.setNull(8, Types.OTHER);
        } else {
            ps.setObject(8, parameter.getLinkedTagId());
        }
        setNullableDouble(ps, 9, parameter.getDiscrepancyDelta());
        ps.setObject(10, timestamptz(parameter.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
        ps.setObject(11, timestamptz(parameter.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private LogbookParameter mapRow(ResultSet rs, int rowNum) throws SQLException {
        return LogbookParameter.loaded(
                (UUID) rs.getObject("id"),
                (UUID) rs.getObject("equipment_id"),
                rs.getString("name"),
                rs.getString("unit"),
                nullableDouble(rs, "min_value"),
                nullableDouble(rs, "max_value"),
                rs.getBoolean("active"),
                (UUID) rs.getObject("linked_tag_id"),
                nullableDouble(rs, "discrepancy_delta"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static void setNullableDouble(java.sql.PreparedStatement ps, int index, Double value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.DOUBLE);
        } else {
            ps.setDouble(index, value);
        }
    }

    private static void setNullableString(java.sql.PreparedStatement ps, int index, String value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

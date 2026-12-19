package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookEquipment;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookEquipmentRepository {

    private static final String COLUMNS =
            "id, site_id, line_id, area_id, business_id, qr_token, active, created_at, updated_at";

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public LogbookEquipmentRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate named) {
        this.jdbc = jdbc;
        this.named = named;
    }

    public Optional<LogbookEquipment> findById(UUID id) {
        List<LogbookEquipment> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM logbook_equipment WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<LogbookEquipment> findAllById(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return named.query(
                "SELECT " + COLUMNS + " FROM logbook_equipment WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                this::mapRow);
    }

    public Optional<LogbookEquipment> findByQrToken(UUID qrToken) {
        List<LogbookEquipment> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_equipment WHERE qr_token = ?", this::mapRow, qrToken);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<LogbookEquipment> findBySiteIdAndLineIdAndBusinessId(
            String siteId, String lineId, String businessId) {
        List<LogbookEquipment> rows = jdbc.query(
                """
                SELECT %s FROM logbook_equipment
                 WHERE site_id = ? AND line_id = ? AND business_id = ?
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId,
                lineId,
                businessId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<LogbookEquipment> findScoped(String siteId, String lineId, boolean activeOnly) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM logbook_equipment WHERE site_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(siteId);
        if (lineId != null) {
            sql.append(" AND line_id = ?");
            args.add(lineId);
        }
        if (activeOnly) {
            sql.append(" AND active = true");
        }
        sql.append(" ORDER BY business_id");
        return jdbc.query(sql.toString(), this::mapRow, args.toArray());
    }

    public LogbookEquipment insert(LogbookEquipment equipment) {
        jdbc.update(
                """
                INSERT INTO logbook_equipment (
                    id, site_id, line_id, area_id, business_id, qr_token, active, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> bindInsert(ps, equipment));
        return equipment;
    }

    public LogbookEquipment upsert(LogbookEquipment equipment) {
        List<LogbookEquipment> rows = jdbc.query(
                """
                INSERT INTO logbook_equipment (
                    id, site_id, line_id, area_id, business_id, qr_token, active, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (site_id, line_id, business_id)
                DO UPDATE SET area_id = COALESCE(EXCLUDED.area_id, logbook_equipment.area_id),
                              updated_at = EXCLUDED.updated_at
                RETURNING id, site_id, line_id, area_id, business_id, qr_token, active, created_at, updated_at
                """,
                ps -> bindInsert(ps, equipment),
                this::mapRow);
        return rows.getFirst();
    }

    public int update(LogbookEquipment equipment) {
        return jdbc.update(
                """
                UPDATE logbook_equipment
                   SET area_id = ?, active = ?, updated_at = ?
                 WHERE id = ?
                """,
                ps -> {
                    if (equipment.getAreaId() == null) {
                        ps.setNull(1, Types.OTHER);
                    } else {
                        ps.setObject(1, equipment.getAreaId());
                    }
                    ps.setBoolean(2, equipment.isActive());
                    ps.setObject(3, timestamptz(equipment.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
                    ps.setObject(4, equipment.getId());
                });
    }

    public LogbookEquipment save(LogbookEquipment equipment) {
        if (findById(equipment.getId()).isPresent()) {
            update(equipment);
        } else {
            insert(equipment);
        }
        return equipment;
    }

    public void delete(LogbookEquipment equipment) {
        jdbc.update("DELETE FROM logbook_equipment WHERE id = ?", equipment.getId());
    }

    private void bindInsert(java.sql.PreparedStatement ps, LogbookEquipment equipment) throws SQLException {
        ps.setObject(1, equipment.getId());
        ps.setString(2, equipment.getSiteId());
        ps.setString(3, equipment.getLineId());
        if (equipment.getAreaId() == null) {
            ps.setNull(4, Types.OTHER);
        } else {
            ps.setObject(4, equipment.getAreaId());
        }
        ps.setString(5, equipment.getBusinessId());
        ps.setObject(6, equipment.getQrToken());
        ps.setBoolean(7, equipment.isActive());
        ps.setObject(8, timestamptz(equipment.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
        ps.setObject(9, timestamptz(equipment.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private LogbookEquipment mapRow(ResultSet rs, int rowNum) throws SQLException {
        return LogbookEquipment.loaded(
                (UUID) rs.getObject("id"),
                rs.getString("site_id"),
                rs.getString("line_id"),
                (UUID) rs.getObject("area_id"),
                rs.getString("business_id"),
                (UUID) rs.getObject("qr_token"),
                rs.getBoolean("active"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static OffsetDateTime timestamptz(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookArea;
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
public class LogbookAreaRepository {

    private static final String COLUMNS = "id, site_id, line_id, name, created_at, updated_at";

    private final JdbcTemplate jdbc;

    public LogbookAreaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LogbookArea> findById(UUID id) {
        List<LogbookArea> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM logbook_area WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<LogbookArea> findBySiteIdAndLineIdAndName(String siteId, String lineId, String name) {
        List<LogbookArea> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM logbook_area WHERE site_id = ? AND line_id = ? AND name = ?",
                this::mapRow,
                siteId,
                lineId,
                name);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public LogbookArea insert(LogbookArea area) {
        jdbc.update(
                """
                INSERT INTO logbook_area (id, site_id, line_id, name, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                ps -> bind(ps, area));
        return area;
    }

    public LogbookArea upsert(LogbookArea area) {
        List<LogbookArea> rows = jdbc.query(
                """
                INSERT INTO logbook_area (id, site_id, line_id, name, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (site_id, line_id, name)
                DO UPDATE SET updated_at = EXCLUDED.updated_at
                RETURNING id, site_id, line_id, name, created_at, updated_at
                """,
                ps -> bind(ps, area),
                this::mapRow);
        return rows.getFirst();
    }

    public int update(LogbookArea area) {
        return jdbc.update(
                """
                UPDATE logbook_area
                   SET name = ?, updated_at = ?
                 WHERE id = ?
                """,
                area.getName(),
                timestamptz(area.getUpdatedAt()),
                area.getId());
    }

    public LogbookArea save(LogbookArea area) {
        if (findById(area.getId()).isPresent()) {
            update(area);
        } else {
            insert(area);
        }
        return area;
    }

    private void bind(java.sql.PreparedStatement ps, LogbookArea area) throws SQLException {
        ps.setObject(1, area.getId());
        ps.setString(2, area.getSiteId());
        ps.setString(3, area.getLineId());
        ps.setString(4, area.getName());
        ps.setObject(5, timestamptz(area.getCreatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
        ps.setObject(6, timestamptz(area.getUpdatedAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private LogbookArea mapRow(ResultSet rs, int rowNum) throws SQLException {
        return LogbookArea.loaded(
                (UUID) rs.getObject("id"),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("name"),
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

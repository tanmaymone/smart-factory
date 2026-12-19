package com.factory.central.registry;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LineRepository {

    private static final String COLUMNS = "site_id, id, name, lifecycle";

    private final JdbcTemplate jdbc;

    public LineRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Line> findById(LineId id) {
        List<Line> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM lines WHERE site_id = ? AND id = ?",
                this::mapRow,
                id.getSiteId(),
                id.getLineId());
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public boolean existsById(LineId id) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM lines WHERE site_id = ? AND id = ?)",
                Boolean.class,
                id.getSiteId(),
                id.getLineId());
        return Boolean.TRUE.equals(exists);
    }

    public List<Line> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM lines ORDER BY site_id ASC, id ASC", this::mapRow);
    }

    public List<Line> findBySiteId(String siteId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM lines WHERE site_id = ? ORDER BY id ASC", this::mapRow, siteId);
    }

    public long count() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM lines", Long.class);
        return count == null ? 0L : count;
    }

    public long countBySiteId(String siteId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM lines WHERE site_id = ?", Long.class, siteId);
        return count == null ? 0L : count;
    }

    public int insertIgnore(Line line) {
        return jdbc.update(
                """
                INSERT INTO lines (site_id, id, name, lifecycle)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (site_id, id) DO NOTHING
                """,
                line.getSiteId(),
                line.getLineId(),
                line.getName(),
                line.getLifecycle().name());
    }

    public Line insert(Line line) {
        jdbc.update(
                """
                INSERT INTO lines (site_id, id, name, lifecycle)
                VALUES (?, ?, ?, ?)
                """,
                line.getSiteId(),
                line.getLineId(),
                line.getName(),
                line.getLifecycle().name());
        return line;
    }

    public int update(Line line) {
        return jdbc.update(
                """
                UPDATE lines
                   SET name = ?, lifecycle = ?
                 WHERE site_id = ? AND id = ?
                """,
                line.getName(),
                line.getLifecycle().name(),
                line.getSiteId(),
                line.getLineId());
    }

    public Line save(Line line) {
        if (findById(new LineId(line.getSiteId(), line.getLineId())).isPresent()) {
            update(line);
        } else {
            insert(line);
        }
        return line;
    }

    public void delete(Line line) {
        jdbc.update("DELETE FROM lines WHERE site_id = ? AND id = ?", line.getSiteId(), line.getLineId());
    }

    public void deleteAll(Iterable<Line> lines) {
        if (lines == null) {
            return;
        }
        for (Line line : lines) {
            delete(line);
        }
    }

    private Line mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Line(
                rs.getString("site_id"),
                rs.getString("id"),
                rs.getString("name"),
                RegistryLifecycle.valueOf(rs.getString("lifecycle")));
    }
}

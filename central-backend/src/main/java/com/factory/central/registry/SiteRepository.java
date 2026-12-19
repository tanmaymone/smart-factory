package com.factory.central.registry;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SiteRepository {

    private static final String COLUMNS = "id, name, timezone, status, lifecycle, site_label, line_label";

    private final JdbcTemplate jdbc;

    public SiteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Site> findById(String id) {
        List<Site> rows = jdbc.query("SELECT " + COLUMNS + " FROM sites WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<Site> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM sites ORDER BY id ASC", this::mapRow);
    }

    public long count() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM sites", Long.class);
        return count == null ? 0L : count;
    }

    public int insertIgnore(Site site) {
        return jdbc.update(
                """
                INSERT INTO sites (id, name, timezone, status, lifecycle, site_label, line_label)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO NOTHING
                """,
                site.getId(),
                site.getName(),
                site.getTimezone(),
                site.getStatus().name(),
                site.getLifecycle().name(),
                site.getSiteLabel(),
                site.getLineLabel());
    }

    public Site insert(Site site) {
        jdbc.update(
                """
                INSERT INTO sites (id, name, timezone, status, lifecycle, site_label, line_label)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                site.getId(),
                site.getName(),
                site.getTimezone(),
                site.getStatus().name(),
                site.getLifecycle().name(),
                site.getSiteLabel(),
                site.getLineLabel());
        return site;
    }

    public int update(Site site) {
        return jdbc.update(
                """
                UPDATE sites
                   SET name = ?, timezone = ?, status = ?, lifecycle = ?, site_label = ?, line_label = ?
                 WHERE id = ?
                """,
                site.getName(),
                site.getTimezone(),
                site.getStatus().name(),
                site.getLifecycle().name(),
                site.getSiteLabel(),
                site.getLineLabel(),
                site.getId());
    }

    public Site save(Site site) {
        if (findById(site.getId()).isPresent()) {
            update(site);
        } else {
            insert(site);
        }
        return site;
    }

    public void delete(Site site) {
        jdbc.update("DELETE FROM sites WHERE id = ?", site.getId());
    }

    private Site mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Site(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("timezone"),
                SiteStatus.valueOf(rs.getString("status")),
                RegistryLifecycle.valueOf(rs.getString("lifecycle")),
                rs.getString("site_label"),
                rs.getString("line_label"));
    }
}

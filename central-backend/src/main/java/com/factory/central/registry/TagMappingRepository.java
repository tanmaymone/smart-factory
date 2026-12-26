package com.factory.central.registry;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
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
public class TagMappingRepository {

    private static final String COLUMNS =
            """
            id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
            data_type, unit, writable, min_value, max_value, deadband, warning_low, warning_high,
            critical_low, critical_high, interlock_rule_key, critical, lifecycle
            """;

    private static final String INSERT_SQL =
            """
            INSERT INTO tag_mappings (
                id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
                data_type, unit, writable, min_value, max_value, deadband, warning_low, warning_high,
                critical_low, critical_high, interlock_rule_key, critical, lifecycle)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String INSERT_IGNORE_SQL =
            INSERT_SQL + " ON CONFLICT (site_id, line_id, tag_code) DO NOTHING RETURNING " + COLUMNS;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public TagMappingRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate named) {
        this.jdbc = jdbc;
        this.named = named;
    }

    public Optional<TagMapping> findById(UUID id) {
        List<TagMapping> rows =
                jdbc.query("SELECT " + COLUMNS + " FROM tag_mappings WHERE id = ?", this::mapRow, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<TagMapping> findAllById(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return named.query(
                "SELECT " + COLUMNS + " FROM tag_mappings WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                this::mapRow);
    }

    public Optional<TagMapping> findBySiteIdAndLineIdAndTagCode(String siteId, String lineId, String tagCode) {
        List<TagMapping> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM tag_mappings WHERE site_id = ? AND line_id = ? AND tag_code = ?",
                this::mapRow,
                siteId,
                lineId,
                tagCode);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<TagMapping> lockBySiteIdAndLineIdAndTagCode(String siteId, String lineId, String tagCode) {
        List<TagMapping> rows = jdbc.query(
                """
                SELECT %s FROM tag_mappings
                 WHERE site_id = ? AND line_id = ? AND tag_code = ?
                 FOR UPDATE
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId,
                lineId,
                tagCode);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<TagMapping> findBySiteIdAndLineIdAndExternalAddress(
            String siteId, String lineId, String externalAddress) {
        return jdbc.query(
                """
                SELECT %s FROM tag_mappings
                 WHERE site_id = ? AND line_id = ? AND external_address = ?
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId,
                lineId,
                externalAddress);
    }

    public List<TagMapping> findBySiteId(String siteId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM tag_mappings WHERE site_id = ? ORDER BY line_id ASC, tag_code ASC",
                this::mapRow,
                siteId);
    }

    public List<TagMapping> findBySiteIdAndLineId(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT %s FROM tag_mappings
                 WHERE site_id = ? AND line_id = ?
                 ORDER BY tag_code ASC
                """
                        .formatted(COLUMNS),
                this::mapRow,
                siteId,
                lineId);
    }

    public long count() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM tag_mappings", Long.class);
        return count == null ? 0L : count;
    }

    public long countBySiteId(String siteId) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM tag_mappings WHERE site_id = ?", Long.class, siteId);
        return count == null ? 0L : count;
    }

    public long countBySiteIdAndLineId(String siteId, String lineId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tag_mappings WHERE site_id = ? AND line_id = ?", Long.class, siteId, lineId);
        return count == null ? 0L : count;
    }

    public List<TagMapping> findFiltered(String siteId, String lineId, Protocol protocol, Boolean writable) {
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(" FROM tag_mappings WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (siteId != null) {
            sql.append(" AND site_id = ?");
            args.add(siteId);
        }
        if (lineId != null) {
            sql.append(" AND line_id = ?");
            args.add(lineId);
        }
        if (protocol != null) {
            sql.append(" AND protocol = ?");
            args.add(protocol.name());
        }
        if (writable != null) {
            sql.append(" AND writable = ?");
            args.add(writable);
        }
        sql.append(" ORDER BY site_id ASC, line_id ASC, tag_code ASC");
        return jdbc.query(sql.toString(), this::mapRow, args.toArray());
    }

    public TagMapping insert(TagMapping tag) {
        jdbc.update(INSERT_SQL, ps -> bind(ps, tag));
        return tag;
    }

    public Optional<TagMapping> insertOnConflictDoNothing(TagMapping tag) {
        List<TagMapping> rows = jdbc.query(INSERT_IGNORE_SQL, ps -> bind(ps, tag), this::mapRow);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public int update(TagMapping tag) {
        return jdbc.update(
                """
                UPDATE tag_mappings
                   SET tag_code = ?, description = ?, protocol = ?, endpoint_url = ?, external_address = ?,
                       data_type = ?, unit = ?, writable = ?, min_value = ?, max_value = ?, deadband = ?,
                       warning_low = ?, warning_high = ?, critical_low = ?, critical_high = ?,
                       interlock_rule_key = ?, critical = ?, lifecycle = ?
                 WHERE id = ?
                """,
                ps -> {
                    ps.setString(1, tag.getTagCode());
                    ps.setString(2, tag.getDescription());
                    ps.setString(3, tag.getProtocol().name());
                    ps.setString(4, tag.getEndpointUrl());
                    ps.setString(5, tag.getExternalAddress());
                    ps.setString(6, tag.getDataType().name());
                    setNullableString(ps, 7, tag.getUnit());
                    ps.setBoolean(8, tag.isWritable());
                    setNullableDouble(ps, 9, tag.getMinValue());
                    setNullableDouble(ps, 10, tag.getMaxValue());
                    ps.setDouble(11, tag.getDeadband());
                    setNullableDouble(ps, 12, tag.getWarningLow());
                    setNullableDouble(ps, 13, tag.getWarningHigh());
                    setNullableDouble(ps, 14, tag.getCriticalLow());
                    setNullableDouble(ps, 15, tag.getCriticalHigh());
                    setNullableString(ps, 16, tag.getInterlockRuleKey());
                    ps.setBoolean(17, tag.isCritical());
                    ps.setString(18, tag.getLifecycle().name());
                    ps.setObject(19, tag.getId());
                });
    }

    public TagMapping save(TagMapping tag) {
        if (findById(tag.getId()).isPresent()) {
            update(tag);
        } else {
            insert(tag);
        }
        return tag;
    }

    public void delete(TagMapping tag) {
        deleteById(tag.getId());
    }

    public void deleteById(UUID id) {
        jdbc.update("DELETE FROM tag_mappings WHERE id = ?", id);
    }

    public void deleteAll(Iterable<TagMapping> tags) {
        if (tags == null) {
            return;
        }
        for (TagMapping tag : tags) {
            delete(tag);
        }
    }

    private void bind(java.sql.PreparedStatement ps, TagMapping tag) throws SQLException {
        ps.setObject(1, tag.getId());
        ps.setString(2, tag.getSiteId());
        ps.setString(3, tag.getLineId());
        ps.setString(4, tag.getTagCode());
        ps.setString(5, tag.getDescription());
        ps.setString(6, tag.getProtocol().name());
        ps.setString(7, tag.getEndpointUrl());
        ps.setString(8, tag.getExternalAddress());
        ps.setString(9, tag.getDataType().name());
        setNullableString(ps, 10, tag.getUnit());
        ps.setBoolean(11, tag.isWritable());
        setNullableDouble(ps, 12, tag.getMinValue());
        setNullableDouble(ps, 13, tag.getMaxValue());
        ps.setDouble(14, tag.getDeadband());
        setNullableDouble(ps, 15, tag.getWarningLow());
        setNullableDouble(ps, 16, tag.getWarningHigh());
        setNullableDouble(ps, 17, tag.getCriticalLow());
        setNullableDouble(ps, 18, tag.getCriticalHigh());
        setNullableString(ps, 19, tag.getInterlockRuleKey());
        ps.setBoolean(20, tag.isCritical());
        ps.setString(21, tag.getLifecycle().name());
    }

    private TagMapping mapRow(ResultSet rs, int rowNum) throws SQLException {
        TagMapping tag = new TagMapping(
                (UUID) rs.getObject("id"),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("tag_code"),
                rs.getString("description"),
                Protocol.valueOf(rs.getString("protocol")),
                rs.getString("endpoint_url"),
                rs.getString("external_address"),
                TagDataType.valueOf(rs.getString("data_type")),
                rs.getString("unit"),
                rs.getBoolean("writable"),
                nullableDouble(rs, "min_value"),
                nullableDouble(rs, "max_value"),
                rs.getDouble("deadband"),
                nullableDouble(rs, "warning_low"),
                nullableDouble(rs, "warning_high"),
                nullableDouble(rs, "critical_low"),
                nullableDouble(rs, "critical_high"),
                rs.getString("interlock_rule_key"),
                RegistryLifecycle.valueOf(rs.getString("lifecycle")));
        tag.restoreCritical(rs.getBoolean("critical"));
        return tag;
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
}

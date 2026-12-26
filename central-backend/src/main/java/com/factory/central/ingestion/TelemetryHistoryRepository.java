package com.factory.central.ingestion;

import com.factory.central.trend.TrendInterval;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TelemetryHistoryRepository {

    private static final String INSERT_SQL =
            """
            INSERT INTO telemetry_history
                (time, site_id, line_id, tag_code, numeric_value, boolean_value, string_value, quality)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String SELECT_SQL =
            """
            SELECT time, site_id, line_id, tag_code, numeric_value, boolean_value, string_value, quality
            FROM telemetry_history
            WHERE site_id = ?
              AND line_id = ?
              AND tag_code = ?
              AND time >= ?
              AND time < ?
            ORDER BY time DESC
            LIMIT ?
            """;

    private static final String STATS_SUMMARY_SQL =
            """
            SELECT COUNT(*) FILTER (WHERE numeric_value IS NOT NULL)::int AS sample_count,
                   MIN(numeric_value) AS min_val,
                   MAX(numeric_value) AS max_val,
                   AVG(numeric_value) AS avg_val,
                   STDDEV_SAMP(numeric_value) AS std_dev,
                   COUNT(*) FILTER (
                     WHERE quality IN ('BAD', 'UNCERTAIN')
                       AND (numeric_value IS NOT NULL OR (boolean_value IS NULL AND string_value IS NULL))
                   )::int AS bad_quality_count,
                   (SELECT time FROM telemetry_history
                     WHERE site_id = ? AND line_id = ? AND tag_code = ?
                       AND time >= ? AND time < ? AND numeric_value IS NOT NULL
                     ORDER BY numeric_value ASC, time ASC LIMIT 1) AS min_at,
                   (SELECT time FROM telemetry_history
                     WHERE site_id = ? AND line_id = ? AND tag_code = ?
                       AND time >= ? AND time < ? AND numeric_value IS NOT NULL
                     ORDER BY numeric_value DESC, time ASC LIMIT 1) AS max_at
            FROM telemetry_history
            WHERE site_id = ?
              AND line_id = ?
              AND tag_code = ?
              AND time >= ?
              AND time < ?
            """;

    private static final String STATS_BUCKETS_SQL =
            """
            SELECT time_bucket(?::interval, time) AS bucket_time,
                   COUNT(*) FILTER (WHERE numeric_value IS NOT NULL)::int AS sample_count,
                   MIN(numeric_value) AS min_val,
                   MAX(numeric_value) AS max_val,
                   AVG(numeric_value) AS avg_val,
                   STDDEV_SAMP(numeric_value) AS std_dev,
                   COUNT(*) FILTER (WHERE quality IN ('BAD', 'UNCERTAIN'))::int AS bad_quality_count
            FROM telemetry_history
            WHERE site_id = ?
              AND line_id = ?
              AND tag_code = ?
              AND time >= ?
              AND time < ?
              AND (
                numeric_value IS NOT NULL
                OR (quality IN ('BAD', 'UNCERTAIN') AND boolean_value IS NULL AND string_value IS NULL)
              )
            GROUP BY bucket_time
            ORDER BY bucket_time ASC
            """;

    private static final String LATEST_PER_TAG_SQL =
            """
            SELECT DISTINCT ON (tag_code)
                time, site_id, line_id, tag_code, numeric_value, boolean_value, string_value, quality
            FROM telemetry_history
            WHERE site_id = ?
              AND line_id = ?
            ORDER BY tag_code, time DESC
            """;

    private final JdbcTemplate jdbcTemplate;

    public TelemetryHistoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void batchInsert(List<TelemetryHistoryRow> rows) {
        if (rows.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(INSERT_SQL, rows, rows.size(), (ps, row) -> {
            ps.setObject(1, OffsetDateTime.ofInstant(row.time(), ZoneOffset.UTC));
            ps.setString(2, row.siteId());
            ps.setString(3, row.lineId());
            ps.setString(4, row.tagCode());
            if (row.numericValue() == null) {
                ps.setObject(5, null);
            } else {
                ps.setDouble(5, row.numericValue());
            }
            if (row.booleanValue() == null) {
                ps.setObject(6, null);
            } else {
                ps.setBoolean(6, row.booleanValue());
            }
            ps.setString(7, row.stringValue());
            ps.setString(8, row.quality());
        });
    }

    public List<TelemetryHistoryRow> findHistory(
            String siteId, String lineId, String tagCode, Instant from, Instant to, int limit) {
        return jdbcTemplate.query(
                SELECT_SQL,
                this::mapRow,
                siteId,
                lineId,
                tagCode,
                OffsetDateTime.ofInstant(from, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(to, ZoneOffset.UTC),
                limit);
    }

    public TelemetrySeriesSummary findTelemetrySummary(
            String siteId, String lineId, String tagCode, Instant from, Instant to) {
        OffsetDateTime fromTs = OffsetDateTime.ofInstant(from, ZoneOffset.UTC);
        OffsetDateTime toTs = OffsetDateTime.ofInstant(to, ZoneOffset.UTC);
        List<TelemetrySeriesSummary> rows = jdbcTemplate.query(
                STATS_SUMMARY_SQL,
                (rs, rowNum) -> new TelemetrySeriesSummary(
                        rs.getInt("sample_count"),
                        toDouble(rs.getObject("min_val")),
                        toInstant(rs.getTimestamp("min_at")),
                        toDouble(rs.getObject("max_val")),
                        toInstant(rs.getTimestamp("max_at")),
                        toDouble(rs.getObject("avg_val")),
                        toDouble(rs.getObject("std_dev")),
                        rs.getInt("bad_quality_count")),
                siteId,
                lineId,
                tagCode,
                fromTs,
                toTs,
                siteId,
                lineId,
                tagCode,
                fromTs,
                toTs,
                siteId,
                lineId,
                tagCode,
                fromTs,
                toTs);
        return rows.isEmpty()
                ? new TelemetrySeriesSummary(0, null, null, null, null, null, null, 0)
                : rows.get(0);
    }

    public List<TelemetrySeriesBucket> findTelemetryBuckets(
            String siteId,
            String lineId,
            String tagCode,
            Instant from,
            Instant to,
            TrendInterval interval) {
        return jdbcTemplate.query(
                STATS_BUCKETS_SQL,
                (rs, rowNum) -> new TelemetrySeriesBucket(
                        rs.getTimestamp("bucket_time").toInstant(),
                        rs.getInt("sample_count"),
                        toDouble(rs.getObject("min_val")),
                        toDouble(rs.getObject("max_val")),
                        toDouble(rs.getObject("avg_val")),
                        toDouble(rs.getObject("std_dev")),
                        rs.getInt("bad_quality_count")),
                interval.postgresInterval(),
                siteId,
                lineId,
                tagCode,
                OffsetDateTime.ofInstant(from, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    private static Double toDouble(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    /** Latest persisted sample per tag in a site/line scope (post-restart cache warm-up). */
    public List<TelemetryHistoryRow> findLatestPerTag(String siteId, String lineId) {
        return jdbcTemplate.query(LATEST_PER_TAG_SQL, this::mapRow, siteId, lineId);
    }

    private TelemetryHistoryRow mapRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        Timestamp ts = rs.getTimestamp("time");
        Instant time = ts.toInstant();
        Double numeric = (Double) rs.getObject("numeric_value");
        Boolean bool = (Boolean) rs.getObject("boolean_value");
        return new TelemetryHistoryRow(
                time,
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("tag_code"),
                numeric,
                bool,
                rs.getString("string_value"),
                rs.getString("quality"));
    }
}

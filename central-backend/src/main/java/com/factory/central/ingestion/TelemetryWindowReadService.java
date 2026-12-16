package com.factory.central.ingestion;

import com.factory.central.ingestion.read.TelemetryWindowReadPort;
import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.ingestion.read.TelemetryBucketAggregation;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.BoundedTelemetryBatch;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.RawTelemetrySampleRow;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.TelemetryRowLimitExceededException;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.TelemetrySampleRow;
import com.factory.central.quality.QualityGate;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TelemetryWindowReadService implements TelemetryWindowReadPort {

    private final NamedParameterJdbcTemplate jdbc;

    public TelemetryWindowReadService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public void streamGoodNumericSamples(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            boolean endInclusive,
            int queryTimeoutMs,
            long maxRows,
            Consumer<TelemetrySampleRow> consumer) {
        if (tagCodes == null || tagCodes.isEmpty()) {
            return;
        }
        jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + queryTimeoutMs + "ms', true)");
        String endOp = endInclusive ? "<=" : "<";
        String sql =
                """
                SELECT time, tag_code, numeric_value, quality
                  FROM telemetry_history
                 WHERE site_id = :siteId AND line_id = :lineId
                   AND tag_code IN (:tagCodes)
                   AND time >= :from AND time %s :to
                   AND upper(btrim(quality)) = 'GOOD'
                   AND numeric_value IS NOT NULL
                   AND numeric_value <> 'NaN'::double precision
                   AND numeric_value <> 'Infinity'::double precision
                   AND numeric_value <> '-Infinity'::double precision
                 ORDER BY tag_code ASC, time ASC
                """
                        .formatted(endOp);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("tagCodes", tagCodes)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        AtomicLong rows = new AtomicLong();
        jdbc.getJdbcTemplate().setFetchSize(500);
        ResultSetExtractor<Void> extractor = rs -> {
            while (rs.next()) {
                long n = rows.incrementAndGet();
                if (n > maxRows) {
                    throw new TelemetryRowLimitExceededException(maxRows);
                }
                String quality = rs.getString("quality");
                if (!QualityGate.requireGood(quality)) {
                    continue;
                }
                double value = rs.getDouble("numeric_value");
                if (!Double.isFinite(value)) {
                    continue;
                }
                Timestamp ts = rs.getTimestamp("time");
                consumer.accept(new TelemetrySampleRow(rs.getString("tag_code"), ts.toInstant(), value));
            }
            return null;
        };
        jdbc.query(sql, params, extractor);
    }

    @Override
    @Transactional(readOnly = true)
    public BoundedTelemetryBatch readSamplesOrderedByTime(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            boolean endInclusive,
            int queryTimeoutMs,
            int maxSamples) {
        if (tagCodes == null || tagCodes.isEmpty() || maxSamples < 1) {
            return new BoundedTelemetryBatch(List.of(), false, 0);
        }
        jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + queryTimeoutMs + "ms', true)");
        String endOp = endInclusive ? "<=" : "<";
        int limit = maxSamples + 1;
        String sql =
                """
                SELECT time, tag_code, numeric_value, quality
                  FROM telemetry_history
                 WHERE site_id = :siteId AND line_id = :lineId
                   AND tag_code IN (:tagCodes)
                   AND time >= :from AND time %s :to
                 ORDER BY time ASC, tag_code ASC
                 LIMIT :limit
                """
                        .formatted(endOp);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("tagCodes", tagCodes)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to))
                .addValue("limit", limit);
        List<RawTelemetrySampleRow> fetched = jdbc.query(
                sql,
                params,
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("time");
                    double num = rs.getDouble("numeric_value");
                    Double numeric = rs.wasNull() ? null : num;
                    return new RawTelemetrySampleRow(
                            rs.getString("tag_code"), ts.toInstant(), numeric, rs.getString("quality"));
                });
        boolean truncated = fetched.size() > maxSamples;
        long totalScanned = truncated ? maxSamples : fetched.size();
        List<RawTelemetrySampleRow> rows = truncated ? List.copyOf(fetched.subList(0, maxSamples)) : List.copyOf(fetched);
        return new BoundedTelemetryBatch(rows, truncated, totalScanned);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QualityBucketRow> readQualityBuckets(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            String postgresInterval,
            TelemetryBucketAggregation aggregation,
            int queryTimeoutMs) {
        if (tagCodes == null || tagCodes.isEmpty()) {
            return List.of();
        }
        jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + queryTimeoutMs + "ms', true)");
        String numericFinite =
                "numeric_value IS NOT NULL AND numeric_value <> 'NaN'::double precision"
                        + " AND numeric_value <> 'Infinity'::double precision"
                        + " AND numeric_value <> '-Infinity'::double precision";
        String qualityWorst =
                """
                CASE
                  WHEN BOOL_OR(quality IS NULL OR upper(btrim(quality)) = 'BAD') THEN 'BAD'
                  WHEN BOOL_OR(upper(btrim(quality)) = 'UNCERTAIN') THEN 'UNCERTAIN'
                  ELSE 'GOOD'
                END
                """;
        String sql;
        if (aggregation == TelemetryBucketAggregation.LAST_IN_BUCKET) {
            sql =
                    """
                    SELECT tag_code,
                           time_bucket(CAST(:interval AS interval), time, CAST(:bucketOrigin AS timestamptz)) AS bucket_start,
                           last(numeric_value, time) AS numeric_value,
                           NULL::double precision AS min_value,
                           NULL::double precision AS max_value,
                           NULL::double precision AS avg_value,
                           last(boolean_value, time) AS boolean_value,
                           last(string_value, time) AS string_value,
                           last(quality, time) AS quality,
                           COUNT(*)::bigint AS sample_count
                      FROM telemetry_history
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND tag_code IN (:tagCodes)
                       AND time >= :from AND time < :to
                     GROUP BY tag_code, bucket_start
                     ORDER BY tag_code ASC, bucket_start ASC
                    """;
        } else {
            sql =
                    """
                    SELECT tag_code,
                           time_bucket(CAST(:interval AS interval), time, CAST(:bucketOrigin AS timestamptz)) AS bucket_start,
                           AVG(numeric_value) FILTER (WHERE %s) AS avg_value,
                           MIN(numeric_value) FILTER (WHERE %s) AS min_value,
                           MAX(numeric_value) FILTER (WHERE %s) AS max_value,
                           last(boolean_value, time) AS boolean_value,
                           last(string_value, time) AS string_value,
                           %s AS quality,
                           COUNT(*)::bigint AS sample_count
                      FROM telemetry_history
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND tag_code IN (:tagCodes)
                       AND time >= :from AND time < :to
                     GROUP BY tag_code, bucket_start
                     ORDER BY tag_code ASC, bucket_start ASC
                    """
                            .formatted(numericFinite, numericFinite, numericFinite, qualityWorst);
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("tagCodes", tagCodes)
                .addValue("from", Timestamp.from(from))
                .addValue("bucketOrigin", Timestamp.from(from))
                .addValue("to", Timestamp.from(to))
                .addValue("interval", postgresInterval);
        return jdbc.query(sql, params, (rs, rowNum) -> {
            Timestamp bucketTs = rs.getTimestamp("bucket_start");
            Double numeric = readNullableDouble(rs, "numeric_value");
            Double min = readNullableDouble(rs, "min_value");
            Double max = readNullableDouble(rs, "max_value");
            Double avg = readNullableDouble(rs, "avg_value");
            Boolean booleanValue = readNullableBoolean(rs, "boolean_value");
            String stringValue = rs.getString("string_value");
            if (aggregation == TelemetryBucketAggregation.AVG && numeric == null) {
                numeric = avg;
            }
            return new QualityBucketRow(
                    rs.getString("tag_code"),
                    bucketTs.toInstant(),
                    numeric,
                    min,
                    max,
                    avg,
                    booleanValue,
                    stringValue,
                    rs.getString("quality"),
                    rs.getLong("sample_count"));
        });
    }

    private static Double readNullableDouble(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        double v = rs.getDouble(column);
        return rs.wasNull() ? null : v;
    }

    private static Boolean readNullableBoolean(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        boolean v = rs.getBoolean(column);
        return rs.wasNull() ? null : v;
    }
}
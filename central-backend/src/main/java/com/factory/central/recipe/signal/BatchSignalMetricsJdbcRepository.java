package com.factory.central.recipe.signal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

@Repository
public class BatchSignalMetricsJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public BatchSignalMetricsJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void batchInsert(List<BatchSignalMetricRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        String sql =
                """
                INSERT INTO batch_signal_metrics (
                    id, batch_run_id, site_id, line_id, tag_code, captured_at,
                    filtered_value, d1_value, d2_value, r2, sample_count, window_sec, valid)
                VALUES (
                    :id, :batchRunId, :siteId, :lineId, :tagCode, :capturedAt,
                    :filteredValue, :d1Value, :d2Value, :r2, :sampleCount, :windowSec, :valid)
                """;
        SqlParameterSource[] params = rows.stream().map(this::toParams).toArray(SqlParameterSource[]::new);
        jdbc.batchUpdate(sql, params);
    }

    public List<PhaseSignalAggregateRow> aggregateForIntervals(
            UUID batchRunId, Instant from, Instant to, boolean endInclusive, Collection<String> tagCodes) {
        if (tagCodes == null || tagCodes.isEmpty()) {
            return List.of();
        }
        String endOp = endInclusive ? "<=" : "<";
        String sql =
                """
                SELECT tag_code,
                       MAX(ABS(d1_value)) FILTER (
                           WHERE d1_value IS NOT NULL
                             AND d1_value <> 'NaN'::double precision
                             AND d1_value <> 'Infinity'::double precision
                             AND d1_value <> '-Infinity'::double precision) AS peak_abs_d1,
                       MAX(ABS(d2_value)) FILTER (
                           WHERE d2_value IS NOT NULL
                             AND d2_value <> 'NaN'::double precision
                             AND d2_value <> 'Infinity'::double precision
                             AND d2_value <> '-Infinity'::double precision) AS peak_abs_d2,
                       AVG(d1_value) FILTER (
                           WHERE d1_value IS NOT NULL
                             AND d1_value <> 'NaN'::double precision
                             AND d1_value <> 'Infinity'::double precision
                             AND d1_value <> '-Infinity'::double precision) AS mean_d1,
                       AVG(d2_value) FILTER (
                           WHERE d2_value IS NOT NULL
                             AND d2_value <> 'NaN'::double precision
                             AND d2_value <> 'Infinity'::double precision
                             AND d2_value <> '-Infinity'::double precision) AS mean_d2,
                       COUNT(*) FILTER (
                           WHERE d1_value IS NOT NULL
                             AND d1_value <> 'NaN'::double precision
                             AND d1_value <> 'Infinity'::double precision
                             AND d1_value <> '-Infinity'::double precision) AS valid_derivative_count,
                       AVG(r2) FILTER (
                           WHERE r2 IS NOT NULL
                             AND r2 <> 'NaN'::double precision) AS mean_r2
                  FROM batch_signal_metrics
                 WHERE batch_run_id = :batchRunId
                   AND valid = TRUE
                   AND tag_code IN (:tagCodes)
                   AND captured_at >= :from
                   AND captured_at %s :to
                 GROUP BY tag_code
                """
                        .formatted(endOp);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("batchRunId", batchRunId)
                .addValue("tagCodes", tagCodes)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        return jdbc.query(
                sql,
                params,
                (rs, rowNum) -> new PhaseSignalAggregateRow(
                        rs.getString("tag_code"),
                        (Double) rs.getObject("peak_abs_d1"),
                        (Double) rs.getObject("peak_abs_d2"),
                        (Double) rs.getObject("mean_d1"),
                        (Double) rs.getObject("mean_d2"),
                        rs.getLong("valid_derivative_count"),
                        (Double) rs.getObject("mean_r2")));
    }

    public record PhaseSignalAggregateRow(
            String tagCode,
            Double peakAbsD1,
            Double peakAbsD2,
            Double meanD1,
            Double meanD2,
            long validDerivativeCount,
            Double meanR2) {}

    private MapSqlParameterSource toParams(BatchSignalMetricRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("batchRunId", row.batchRunId())
                .addValue("siteId", row.siteId())
                .addValue("lineId", row.lineId())
                .addValue("tagCode", row.tagCode())
                .addValue("capturedAt", Timestamp.from(row.capturedAt()))
                .addValue("filteredValue", row.filteredValue())
                .addValue("d1Value", row.d1Value())
                .addValue("d2Value", row.d2Value())
                .addValue("r2", row.r2())
                .addValue("sampleCount", row.sampleCount())
                .addValue("windowSec", row.windowSec())
                .addValue("valid", row.valid());
    }
}
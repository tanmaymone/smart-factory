package com.factory.central.recipe.signal;

import java.sql.Timestamp;
import java.util.List;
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
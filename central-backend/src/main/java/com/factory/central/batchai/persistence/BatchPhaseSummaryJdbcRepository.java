package com.factory.central.batchai.persistence;

import com.factory.central.batchai.domain.PhaseSummaryStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BatchPhaseSummaryJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public BatchPhaseSummaryJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void acquirePhaseLock(UUID batchRunId, UUID phaseId) {
        String key = batchRunId + ":" + phaseId;
        jdbc.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", key),
                rs -> null);
    }

    public int upsert(BatchPhaseSummaryRow row) {
        String sql =
                """
                INSERT INTO batch_phase_summary (
                    id, batch_run_id, recipe_version_id, phase_id, site_id, line_id, phase_code,
                    sequence_order, extraction_status, window_start, window_end, duration_sec,
                    telemetry_stats_jsonb, command_stats_jsonb, logbook_snapshot_jsonb,
                    logbook_reading_count, logbook_truncated, extracted_at, finalized_at
                ) VALUES (
                    :id, :batchRunId, :recipeVersionId, :phaseId, :siteId, :lineId, :phaseCode,
                    :sequenceOrder, :extractionStatus, :windowStart, :windowEnd, :durationSec,
                    CAST(:telemetryStats AS jsonb), CAST(:commandStats AS jsonb), CAST(:logbookSnapshot AS jsonb),
                    :logbookReadingCount, :logbookTruncated, :extractedAt, :finalizedAt
                )
                ON CONFLICT (batch_run_id, phase_id) DO UPDATE SET
                    extraction_status      = EXCLUDED.extraction_status,
                    window_start           = EXCLUDED.window_start,
                    window_end             = EXCLUDED.window_end,
                    duration_sec           = EXCLUDED.duration_sec,
                    telemetry_stats_jsonb  = EXCLUDED.telemetry_stats_jsonb,
                    command_stats_jsonb    = EXCLUDED.command_stats_jsonb,
                    logbook_snapshot_jsonb = EXCLUDED.logbook_snapshot_jsonb,
                    logbook_reading_count  = EXCLUDED.logbook_reading_count,
                    logbook_truncated      = EXCLUDED.logbook_truncated,
                    extracted_at           = EXCLUDED.extracted_at,
                    finalized_at           = EXCLUDED.finalized_at
                WHERE (
                        batch_phase_summary.extraction_status <> 'FINALIZED'
                        AND EXCLUDED.extraction_status = 'FINALIZED'
                      )
                   OR EXCLUDED.window_end > batch_phase_summary.window_end
                   OR (
                       EXCLUDED.window_end = batch_phase_summary.window_end
                       AND (
                           batch_phase_summary.extraction_status <> 'FINALIZED'
                           OR EXCLUDED.extraction_status = 'FINALIZED'
                       )
                   )
                """;
        return jdbc.update(sql, toParams(row, row.id()));
    }

    public List<BatchPhaseSummaryRow> listByBatch(UUID batchRunId, UUID phaseId) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT id, batch_run_id, recipe_version_id, phase_id, site_id, line_id, phase_code,
                       sequence_order, extraction_status, window_start, window_end, duration_sec,
                       telemetry_stats_jsonb::text, command_stats_jsonb::text, logbook_snapshot_jsonb::text,
                       logbook_reading_count, logbook_truncated, extracted_at, finalized_at
                  FROM batch_phase_summary
                 WHERE batch_run_id = :batchRunId
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("batchRunId", batchRunId);
        if (phaseId != null) {
            sql.append(" AND phase_id = :phaseId");
            params.addValue("phaseId", phaseId);
        }
        sql.append(" ORDER BY sequence_order ASC, phase_id ASC");
        return jdbc.query(sql.toString(), params, (rs, rowNum) -> mapRow(rs));
    }

    public Optional<BatchPhaseSummaryRow> findByBatchAndPhase(UUID batchRunId, UUID phaseId) {
        List<BatchPhaseSummaryRow> rows = listByBatch(batchRunId, phaseId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<BatchPhaseSummaryRow> listFinalizedByBatchIds(List<UUID> batchIds) {
        if (batchIds == null || batchIds.isEmpty()) {
            return List.of();
        }
        List<BatchPhaseSummaryRow> rows = new ArrayList<>();
        for (UUID batchId : batchIds) {
            for (BatchPhaseSummaryRow row : listByBatch(batchId, null)) {
                if (row.extractionStatus() == PhaseSummaryStatus.FINALIZED) {
                    rows.add(row);
                }
            }
        }
        rows.sort(
                java.util.Comparator.comparing(BatchPhaseSummaryRow::batchRunId)
                        .thenComparingInt(BatchPhaseSummaryRow::sequenceOrder));
        return rows;
    }

    public boolean hasInProgressForBatch(UUID batchRunId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(1) FROM batch_phase_summary WHERE batch_run_id = :batchId AND extraction_status = 'IN_PROGRESS'",
                new MapSqlParameterSource("batchId", batchRunId),
                Long.class);
        return count != null && count > 0;
    }

    public List<UUID> findFinalizedPhaseIds(UUID batchRunId) {
        return jdbc.query(
                """
                SELECT phase_id FROM batch_phase_summary
                 WHERE batch_run_id = :batchId AND extraction_status = 'FINALIZED'
                """,
                new MapSqlParameterSource("batchId", batchRunId),
                (rs, row) -> rs.getObject("phase_id", UUID.class));
    }

    private static MapSqlParameterSource toParams(BatchPhaseSummaryRow row, UUID id) {
        return new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("batchRunId", row.batchRunId())
                .addValue("recipeVersionId", row.recipeVersionId())
                .addValue("phaseId", row.phaseId())
                .addValue("siteId", row.siteId())
                .addValue("lineId", row.lineId())
                .addValue("phaseCode", row.phaseCode())
                .addValue("sequenceOrder", row.sequenceOrder())
                .addValue("extractionStatus", row.extractionStatus().name())
                .addValue("windowStart", Timestamp.from(row.windowStart()))
                .addValue("windowEnd", Timestamp.from(row.windowEnd()))
                .addValue("durationSec", row.durationSec())
                .addValue("telemetryStats", row.telemetryStatsJson())
                .addValue("commandStats", row.commandStatsJson())
                .addValue("logbookSnapshot", row.logbookSnapshotJson())
                .addValue("logbookReadingCount", row.logbookReadingCount())
                .addValue("logbookTruncated", row.logbookTruncated())
                .addValue("extractedAt", Timestamp.from(row.extractedAt()))
                .addValue("finalizedAt", row.finalizedAt() == null ? null : Timestamp.from(row.finalizedAt()));
    }

    private static BatchPhaseSummaryRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        PhaseSummaryStatus status = PhaseSummaryStatus.valueOf(rs.getString("extraction_status"));
        Timestamp finalized = rs.getTimestamp("finalized_at");
        return new BatchPhaseSummaryRow(
                rs.getObject("id", UUID.class),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getObject("phase_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("phase_code"),
                rs.getInt("sequence_order"),
                status,
                rs.getTimestamp("window_start").toInstant(),
                rs.getTimestamp("window_end").toInstant(),
                rs.getDouble("duration_sec"),
                rs.getString("telemetry_stats_jsonb"),
                rs.getString("command_stats_jsonb"),
                rs.getString("logbook_snapshot_jsonb"),
                rs.getInt("logbook_reading_count"),
                rs.getBoolean("logbook_truncated"),
                rs.getTimestamp("extracted_at").toInstant(),
                finalized == null ? null : finalized.toInstant());
    }

    public static List<UUID> copyDistinct(List<UUID> ids) {
        return ids == null ? List.of() : new ArrayList<>(ids.stream().distinct().toList());
    }
}
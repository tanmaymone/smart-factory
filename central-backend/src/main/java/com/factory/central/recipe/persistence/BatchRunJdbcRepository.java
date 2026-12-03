package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.BatchPhaseHistoryEntry;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.PhaseTransitionSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BatchRunJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public BatchRunJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public long countByScope(String siteId, String lineId) {
        if (lineId == null) {
            Long n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM batch_run WHERE site_id = :siteId", Map.of("siteId", siteId), Long.class);
            return n == null ? 0L : n;
        }
        Long n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM batch_run WHERE site_id = :siteId AND line_id = :lineId",
                Map.of("siteId", siteId, "lineId", lineId),
                Long.class);
        return n == null ? 0L : n;
    }

    public boolean hasActiveBatch(String siteId, String lineId, UUID excludeBatchId) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("siteId", siteId).addValue("lineId", lineId);
        String sql =
                """
                SELECT COUNT(*) FROM batch_run
                 WHERE site_id = :siteId AND line_id = :lineId
                   AND status IN ('RUNNING', 'PAUSED')
                """;
        if (excludeBatchId != null) {
            sql += " AND id <> :exclude";
            params.addValue("exclude", excludeBatchId);
        }
        Long n = jdbc.queryForObject(sql, params, Long.class);
        return n != null && n > 0;
    }

    public Optional<BatchRun> findById(UUID batchId) {
        return query("id = :id", Map.of("id", batchId));
    }

    public Optional<BatchRun> findRunningBySiteAndLine(String siteId, String lineId) {
        return query(
                "site_id = :siteId AND line_id = :lineId AND status = 'RUNNING'",
                Map.of("siteId", siteId, "lineId", lineId));
    }

    public List<BatchRun> findAllRunning() {
        return jdbc.query(batchSelect() + " WHERE status = 'RUNNING' ORDER BY site_id, line_id", this::map);
    }

    public Optional<BatchRun> lockBatchForUpdate(UUID batchId) {
        return query("id = :id FOR UPDATE", Map.of("id", batchId));
    }

    public void insert(BatchRun batch) {
        jdbc.update(
                """
                INSERT INTO batch_run (
                    id, site_id, line_id, recipe_version_id, batch_code, status, current_phase_id,
                    auto_command_enabled, batch_context_jsonb, started_by, started_at, ended_at,
                    outcome_grade, notes, created_by, created_at)
                VALUES (
                    :id, :siteId, :lineId, :recipeVersionId, :batchCode, :status, :currentPhaseId,
                    :autoCommandEnabled, :batchContext::jsonb, :startedBy, :startedAt, :endedAt,
                    :outcomeGrade, :notes, :createdBy, :createdAt)
                """,
                batchParams(batch));
    }

    public void update(BatchRun batch) {
        jdbc.update(
                """
                UPDATE batch_run SET status = :status, current_phase_id = :currentPhaseId,
                       batch_context_jsonb = :batchContext::jsonb, started_by = :startedBy,
                       started_at = :startedAt, ended_at = :endedAt, outcome_grade = :outcomeGrade, notes = :notes
                 WHERE id = :id
                """,
                batchParams(batch));
    }

    public List<BatchRun> list(
            String siteId, String lineId, String status, UUID recipeVersionId, int page, int size) {
        StringBuilder sql = new StringBuilder(batchSelect() + " WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = :status");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (recipeVersionId != null) {
            sql.append(" AND recipe_version_id = :recipeVersionId");
            params.addValue("recipeVersionId", recipeVersionId);
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", size);
        params.addValue("offset", (long) page * size);
        return jdbc.query(sql.toString(), params, this::map);
    }

    public long count(String siteId, String lineId, String status, UUID recipeVersionId) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM batch_run WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = :status");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (recipeVersionId != null) {
            sql.append(" AND recipe_version_id = :recipeVersionId");
            params.addValue("recipeVersionId", recipeVersionId);
        }
        Long n = jdbc.queryForObject(sql.toString(), params, Long.class);
        return n == null ? 0L : n;
    }

    public void appendPhaseHistory(BatchPhaseHistoryEntry entry) {
        jdbc.update(
                """
                INSERT INTO batch_phase_history (
                    id, batch_run_id, from_phase_id, to_phase_id, transition_source,
                    actor_or_rule_id, transitioned_at)
                VALUES (
                    :id, :batchRunId, :fromPhaseId, :toPhaseId, :source,
                    :actorOrRuleId, :transitionedAt)
                """,
                new MapSqlParameterSource()
                        .addValue("id", entry.id())
                        .addValue("batchRunId", entry.batchRunId())
                        .addValue("fromPhaseId", entry.fromPhaseId())
                        .addValue("toPhaseId", entry.toPhaseId())
                        .addValue("source", entry.transitionSource().name())
                        .addValue("actorOrRuleId", entry.actorOrRuleId())
                        .addValue("transitionedAt", Timestamp.from(entry.transitionedAt())));
    }

    public List<BatchPhaseHistoryEntry> listPhaseHistory(UUID batchRunId) {
        return jdbc.query(
                """
                SELECT id, batch_run_id, from_phase_id, to_phase_id, transition_source,
                       actor_or_rule_id, transitioned_at
                  FROM batch_phase_history
                 WHERE batch_run_id = :batchRunId
                 ORDER BY transitioned_at ASC, id ASC
                """,
                Map.of("batchRunId", batchRunId),
                BatchRunJdbcRepository::mapHistory);
    }

    private Optional<BatchRun> query(String where, Map<String, ?> params) {
        List<BatchRun> rows = jdbc.query(batchSelect() + " WHERE " + where, params, this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static String batchSelect() {
        return """
                SELECT id, site_id, line_id, recipe_version_id, batch_code, status, current_phase_id,
                       auto_command_enabled, batch_context_jsonb, created_by, created_at,
                       started_by, started_at, ended_at, outcome_grade, notes
                  FROM batch_run
                """;
    }

    private MapSqlParameterSource batchParams(BatchRun b) {
        return new MapSqlParameterSource()
                .addValue("id", b.id())
                .addValue("siteId", b.siteId())
                .addValue("lineId", b.lineId())
                .addValue("recipeVersionId", b.recipeVersionId())
                .addValue("batchCode", b.batchCode())
                .addValue("status", b.status().name())
                .addValue("currentPhaseId", b.currentPhaseId())
                .addValue("autoCommandEnabled", b.autoCommandEnabled())
                .addValue("batchContext", jsonb.writeBatchContext(b.batchContext()))
                .addValue("createdBy", b.createdBy())
                .addValue("createdAt", Timestamp.from(b.createdAt()))
                .addValue("startedBy", b.startedBy())
                .addValue("startedAt", b.startedAt() == null ? null : Timestamp.from(b.startedAt()))
                .addValue("endedAt", b.endedAt() == null ? null : Timestamp.from(b.endedAt()))
                .addValue("outcomeGrade", b.outcomeGrade())
                .addValue("notes", b.notes());
    }

    private BatchRun map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp startedAt = rs.getTimestamp("started_at");
        Timestamp endedAt = rs.getTimestamp("ended_at");
        return new BatchRun(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getString("batch_code"),
                BatchRunStatus.valueOf(rs.getString("status")),
                rs.getObject("current_phase_id", UUID.class),
                rs.getBoolean("auto_command_enabled"),
                jsonb.readBatchContext(rs.getString("batch_context_jsonb")),
                rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("started_by"),
                startedAt == null ? null : startedAt.toInstant(),
                endedAt == null ? null : endedAt.toInstant(),
                rs.getString("outcome_grade"),
                rs.getString("notes"));
    }

    private static BatchPhaseHistoryEntry mapHistory(ResultSet rs, int rowNum) throws SQLException {
        return new BatchPhaseHistoryEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("from_phase_id", UUID.class),
                rs.getObject("to_phase_id", UUID.class),
                PhaseTransitionSource.valueOf(rs.getString("transition_source")),
                rs.getString("actor_or_rule_id"),
                rs.getTimestamp("transitioned_at").toInstant());
    }
}
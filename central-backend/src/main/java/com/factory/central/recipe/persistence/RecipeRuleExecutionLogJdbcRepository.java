package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.RecipeRuleExecutionLog;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.domain.RuleExecutionOutcome;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RecipeRuleExecutionLogJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public RecipeRuleExecutionLogJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public void insert(RecipeRuleExecutionLog log) {
        jdbc.update(
                """
                INSERT INTO recipe_rule_execution_log (
                    id, batch_run_id, recipe_rule_id, phase_id, triggered_at, input_vector_jsonb,
                    execution_mode, outcome, detail, command_id, proposal_id)
                VALUES (
                    :id, :batchId, :ruleId, :phaseId, :triggeredAt, :vector::jsonb,
                    :mode, :outcome, :detail, :commandId, :proposalId)
                """,
                new MapSqlParameterSource()
                        .addValue("id", log.id())
                        .addValue("batchId", log.batchRunId())
                        .addValue("ruleId", log.recipeRuleId())
                        .addValue("phaseId", log.phaseId())
                        .addValue("triggeredAt", Timestamp.from(log.triggeredAt()))
                        .addValue("vector", jsonb.writeTriggerVector(log.inputVector()))
                        .addValue("mode", log.executionMode().name())
                        .addValue("outcome", log.outcome().name())
                        .addValue("detail", log.detail())
                        .addValue("commandId", log.commandId())
                        .addValue("proposalId", log.proposalId()));
    }

    public List<RecipeRuleExecutionLog> listByBatch(
            UUID batchRunId, UUID ruleId, String outcomeFilter, int page, int size) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT id, batch_run_id, recipe_rule_id, phase_id, triggered_at, input_vector_jsonb,
                       execution_mode, outcome, detail, command_id, proposal_id
                  FROM recipe_rule_execution_log
                 WHERE batch_run_id = :batchId
                """);
        MapSqlParameterSource params = new MapSqlParameterSource("batchId", batchRunId);
        if (ruleId != null) {
            sql.append(" AND recipe_rule_id = :ruleId");
            params.addValue("ruleId", ruleId);
        }
        if (outcomeFilter != null && !outcomeFilter.isBlank()) {
            sql.append(" AND outcome = :outcome");
            params.addValue("outcome", outcomeFilter.trim().toUpperCase());
        }
        sql.append(" ORDER BY triggered_at DESC, id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", size);
        params.addValue("offset", (long) page * size);
        return jdbc.query(sql.toString(), params, this::map);
    }

    public long countByBatch(UUID batchRunId, UUID ruleId, String outcomeFilter) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM recipe_rule_execution_log WHERE batch_run_id = :batchId");
        MapSqlParameterSource params = new MapSqlParameterSource("batchId", batchRunId);
        if (ruleId != null) {
            sql.append(" AND recipe_rule_id = :ruleId");
            params.addValue("ruleId", ruleId);
        }
        if (outcomeFilter != null && !outcomeFilter.isBlank()) {
            sql.append(" AND outcome = :outcome");
            params.addValue("outcome", outcomeFilter.trim().toUpperCase());
        }
        Long n = jdbc.queryForObject(sql.toString(), params, Long.class);
        return n == null ? 0L : n;
    }

    public Instant lastFiredAt(UUID batchRunId, UUID recipeRuleId) {
        List<Timestamp> rows = jdbc.query(
                """
                SELECT triggered_at FROM recipe_rule_execution_log
                 WHERE batch_run_id = :batchId AND recipe_rule_id = :ruleId
                 ORDER BY triggered_at DESC LIMIT 1
                """,
                Map.of("batchId", batchRunId, "ruleId", recipeRuleId),
                (rs, row) -> rs.getTimestamp("triggered_at"));
        return rows.isEmpty() ? null : rows.getFirst().toInstant();
    }

    private RecipeRuleExecutionLog map(ResultSet rs, int rowNum) throws SQLException {
        return new RecipeRuleExecutionLog(
                rs.getObject("id", UUID.class),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("recipe_rule_id", UUID.class),
                rs.getObject("phase_id", UUID.class),
                rs.getTimestamp("triggered_at").toInstant(),
                jsonb.readTriggerVector(rs.getString("input_vector_jsonb")),
                RuleExecutionMode.valueOf(rs.getString("execution_mode")),
                RuleExecutionOutcome.valueOf(rs.getString("outcome")),
                rs.getString("detail"),
                rs.getObject("command_id", UUID.class),
                rs.getObject("proposal_id", UUID.class));
    }
}
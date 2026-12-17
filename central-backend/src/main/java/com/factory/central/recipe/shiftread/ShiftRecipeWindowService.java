package com.factory.central.recipe.shiftread;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShiftRecipeWindowService implements ShiftRecipeWindowPort {

    private final NamedParameterJdbcTemplate jdbc;

    public ShiftRecipeWindowService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShiftBatchSummary> summarize(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxBatches, int maxRuleRows) {
        int batchCap = Math.max(1, maxBatches);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("batchLimit", batchCap);
        List<BatchRow> batches = jdbc.query(
                """
                SELECT br.id, br.batch_code, br.status, br.outcome_grade, rp.phase_code
                  FROM batch_run br
                  LEFT JOIN recipe_phase rp ON rp.id = br.current_phase_id
                 WHERE br.site_id = :siteId AND br.line_id = :lineId
                   AND br.started_at IS NOT NULL AND br.started_at < :to
                   AND (br.ended_at IS NULL OR br.ended_at >= :from)
                 ORDER BY br.started_at DESC
                 LIMIT :batchLimit
                """,
                params,
                (rs, row) -> new BatchRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("batch_code"),
                        rs.getString("status"),
                        rs.getString("outcome_grade"),
                        rs.getString("phase_code")));
        if (batches.isEmpty()) {
            return List.of();
        }
        List<UUID> batchIds = batches.stream().map(BatchRow::id).toList();
        MapSqlParameterSource ruleParams = new MapSqlParameterSource()
                .addValue("batchIds", batchIds)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("ruleLimit", Math.max(1, maxRuleRows));
        Map<UUID, List<RuleOutcomeCount>> outcomes = new HashMap<>();
        jdbc.query(
                """
                SELECT batch_run_id, execution_mode, outcome, COUNT(*)::bigint AS cnt
                  FROM recipe_rule_execution_log
                 WHERE batch_run_id IN (:batchIds)
                   AND triggered_at >= :from AND triggered_at < :to
                 GROUP BY batch_run_id, execution_mode, outcome
                 ORDER BY batch_run_id
                """,
                ruleParams,
                rs -> {
                    while (rs.next()) {
                        UUID batchId = rs.getObject("batch_run_id", UUID.class);
                        outcomes.computeIfAbsent(batchId, ignored -> new ArrayList<>())
                                .add(new RuleOutcomeCount(
                                        rs.getString("execution_mode"),
                                        rs.getString("outcome"),
                                        rs.getLong("cnt")));
                    }
                });
        List<ShiftBatchSummary> out = new ArrayList<>();
        for (BatchRow b : batches) {
            out.add(new ShiftBatchSummary(
                    b.id(),
                    b.batchCode(),
                    b.status(),
                    b.outcomeGrade(),
                    b.phaseCode(),
                    List.copyOf(outcomes.getOrDefault(b.id(), List.of()))));
        }
        return List.copyOf(out);
    }

    private record BatchRow(
            UUID id, String batchCode, String status, String outcomeGrade, String phaseCode) {}
}
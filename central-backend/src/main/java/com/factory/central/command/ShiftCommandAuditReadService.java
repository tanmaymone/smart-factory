package com.factory.central.command;

import com.factory.central.command.read.ShiftCommandAuditReadPort;
import com.factory.central.command.read.ShiftCommandAuditReadPort.CommandFailureSample;
import com.factory.central.command.read.ShiftCommandAuditReadPort.ShiftCommandWindowSummary;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ShiftCommandAuditReadService implements ShiftCommandAuditReadPort {

    private static final int QUERY_TIMEOUT_MS = 15_000;
    private static final List<String> FAILURE_STATUSES =
            List.of("REJECTED_VALIDATION", "REJECTED_INTERLOCK", "FAILED_EDGE", "TIMEOUT");

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate readOnlyTx;

    public ShiftCommandAuditReadService(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
    }

    @Override
    public ShiftCommandWindowSummary summarizeWindow(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxFailures) {
        return readOnlyTx.execute(status -> {
            jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + QUERY_TIMEOUT_MS + "ms', true)");
            MapSqlParameterSource base = new MapSqlParameterSource()
                    .addValue("siteId", siteId)
                    .addValue("lineId", lineId)
                    .addValue("from", Timestamp.from(from))
                    .addValue("to", Timestamp.from(toExclusive));
            Long total = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM command_audit_logs
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND created_at >= :from AND created_at < :to
                    """,
                    base,
                    Long.class);
            Map<String, Long> byStatus = groupCounts(
                    """
                    SELECT status, COUNT(*)::bigint AS cnt FROM command_audit_logs
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND created_at >= :from AND created_at < :to
                     GROUP BY status
                    """,
                    base,
                    "status");
            Map<String, Long> byOrigin = groupCounts(
                    """
                    SELECT origin_type, COUNT(*)::bigint AS cnt FROM command_audit_logs
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND created_at >= :from AND created_at < :to
                     GROUP BY origin_type
                    """,
                    base,
                    "origin_type");
            int cap = Math.max(1, maxFailures);
            MapSqlParameterSource failParams = new MapSqlParameterSource()
                    .addValue("siteId", siteId)
                    .addValue("lineId", lineId)
                    .addValue("from", Timestamp.from(from))
                    .addValue("to", Timestamp.from(toExclusive))
                    .addValue("statuses", FAILURE_STATUSES)
                    .addValue("limit", cap);
            List<CommandFailureSample> failures = jdbc.query(
                    """
                    SELECT command_id, tag_code, status, origin_type, batch_run_id, recipe_rule_id,
                           proposal_id, ai_suggestion_id, created_at
                      FROM command_audit_logs
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND created_at >= :from AND created_at < :to
                       AND status IN (:statuses)
                     ORDER BY created_at DESC, command_id DESC
                     LIMIT :limit
                    """,
                    failParams,
                    (rs, row) -> new CommandFailureSample(
                            rs.getObject("command_id", UUID.class),
                            rs.getString("tag_code"),
                            rs.getString("status"),
                            rs.getString("origin_type"),
                            rs.getObject("batch_run_id", UUID.class),
                            rs.getObject("recipe_rule_id", UUID.class),
                            rs.getObject("proposal_id", UUID.class),
                            rs.getObject("ai_suggestion_id", UUID.class),
                            rs.getTimestamp("created_at").toInstant()));
            return new ShiftCommandWindowSummary(
                    total == null ? 0L : total, byStatus, byOrigin, failures);
        });
    }

    private Map<String, Long> groupCounts(String sql, MapSqlParameterSource params, String keyCol) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query(sql, params, rs -> {
            while (rs.next()) {
                out.put(rs.getString(keyCol), rs.getLong("cnt"));
            }
        });
        return Map.copyOf(out);
    }
}
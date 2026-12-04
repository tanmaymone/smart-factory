package com.factory.central.command;

import com.factory.central.command.read.BatchCommandInterventionPort;
import com.factory.central.command.read.BatchCommandInterventionPort.CommandInterventionRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchCommandInterventionReadService implements BatchCommandInterventionPort {

    private final NamedParameterJdbcTemplate jdbc;

    public BatchCommandInterventionReadService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommandInterventionRow> findInWindow(
            String siteId, String lineId, UUID batchRunId, Instant from, Instant toInclusive) {
        String sql =
                """
                SELECT command_id, site_id, line_id, tag_code, requested_value, previous_value,
                       applied_value, status, origin_type, created_at
                  FROM command_audit_logs
                 WHERE site_id = :siteId AND line_id = :lineId
                   AND created_at >= :from AND created_at <= :to
                   AND (batch_run_id IS NULL OR batch_run_id = :batchRunId)
                 ORDER BY created_at ASC, command_id ASC
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toInclusive))
                .addValue("batchRunId", batchRunId);
        return jdbc.query(
                sql,
                params,
                (rs, row) -> new CommandInterventionRow(
                        rs.getObject("command_id", UUID.class),
                        rs.getString("site_id"),
                        rs.getString("line_id"),
                        rs.getString("tag_code"),
                        rs.getString("requested_value"),
                        rs.getString("previous_value"),
                        rs.getString("applied_value"),
                        rs.getString("status"),
                        rs.getString("origin_type"),
                        rs.getTimestamp("created_at").toInstant()));
    }
}
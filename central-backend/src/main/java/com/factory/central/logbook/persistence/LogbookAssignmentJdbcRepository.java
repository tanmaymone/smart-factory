package com.factory.central.logbook.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookAssignmentJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookAssignmentJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int insert(
            String operatorActorId,
            String supervisorActorId,
            String siteId,
            String assignedBy,
            Instant assignedAt) {
        String sql =
                """
                INSERT INTO logbook_operator_supervisor (
                    operator_actor_id, supervisor_actor_id, site_id, assigned_by, assigned_at
                ) VALUES (
                    :operatorId, :supervisorId, :siteId, :assignedBy, :assignedAt
                )
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("operatorId", operatorActorId)
                .addValue("supervisorId", supervisorActorId)
                .addValue("siteId", siteId)
                .addValue("assignedBy", assignedBy)
                .addValue("assignedAt", Timestamp.from(assignedAt));
        return jdbcTemplate.update(sql, params);
    }

    public int delete(String operatorActorId, String supervisorActorId, String siteId) {
        return jdbcTemplate.update(
                """
                DELETE FROM logbook_operator_supervisor
                 WHERE operator_actor_id = :operatorId
                   AND supervisor_actor_id = :supervisorId
                   AND site_id = :siteId
                """,
                Map.of(
                        "operatorId", operatorActorId,
                        "supervisorId", supervisorActorId,
                        "siteId", siteId));
    }

    public boolean exists(String operatorActorId, String supervisorActorId, String siteId) {
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(1) FROM logbook_operator_supervisor
                 WHERE operator_actor_id = :operatorId
                   AND supervisor_actor_id = :supervisorId
                   AND site_id = :siteId
                """,
                Map.of(
                        "operatorId", operatorActorId,
                        "supervisorId", supervisorActorId,
                        "siteId", siteId),
                Long.class);
        return count != null && count > 0;
    }

    public List<AssignmentRow> findAll(String siteId, String supervisorActorId, String operatorActorId) {
        StringBuilder sql =
                new StringBuilder(
                        """
                        SELECT operator_actor_id, supervisor_actor_id, site_id, assigned_by, assigned_at
                          FROM logbook_operator_supervisor
                         WHERE 1=1
                        """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (supervisorActorId != null && !supervisorActorId.isBlank()) {
            sql.append(" AND supervisor_actor_id = :supervisorId");
            params.addValue("supervisorId", supervisorActorId.trim());
        }
        if (operatorActorId != null && !operatorActorId.isBlank()) {
            sql.append(" AND operator_actor_id = :operatorId");
            params.addValue("operatorId", operatorActorId.trim());
        }
        sql.append(" ORDER BY assigned_at DESC");
        return jdbcTemplate.query(
                sql.toString(),
                params,
                (rs, rowNum) ->
                        new AssignmentRow(
                                rs.getString("operator_actor_id"),
                                rs.getString("supervisor_actor_id"),
                                rs.getString("site_id"),
                                rs.getString("assigned_by"),
                                rs.getTimestamp("assigned_at").toInstant()));
    }

    public record AssignmentRow(
            String operatorActorId,
            String supervisorActorId,
            String siteId,
            String assignedBy,
            Instant assignedAt) {}
}
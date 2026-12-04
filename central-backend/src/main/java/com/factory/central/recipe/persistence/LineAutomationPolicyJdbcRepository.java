package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.LineAutomationPolicy;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LineAutomationPolicyJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public LineAutomationPolicyJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LineAutomationPolicy> find(String siteId, String lineId) {
        return jdbc.query(
                        """
                        SELECT site_id, line_id, auto_command_enabled, updated_by, updated_at
                          FROM line_automation_policy
                         WHERE site_id = :siteId AND line_id = :lineId
                        """,
                        Map.of("siteId", siteId, "lineId", lineId),
                        this::map)
                .stream()
                .findFirst();
    }

    public boolean upsert(LineAutomationPolicy policy) {
        int updated = jdbc.update(
                """
                INSERT INTO line_automation_policy (site_id, line_id, auto_command_enabled, updated_by, updated_at)
                VALUES (:siteId, :lineId, :enabled, :updatedBy, :updatedAt)
                ON CONFLICT (site_id, line_id) DO UPDATE SET
                    auto_command_enabled = EXCLUDED.auto_command_enabled,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = EXCLUDED.updated_at
                """,
                Map.of(
                        "siteId",
                        policy.siteId(),
                        "lineId",
                        policy.lineId(),
                        "enabled",
                        policy.autoCommandEnabled(),
                        "updatedBy",
                        policy.updatedBy(),
                        "updatedAt",
                        Timestamp.from(policy.updatedAt())));
        return updated > 0;
    }

    private LineAutomationPolicy map(ResultSet rs, int rowNum) throws SQLException {
        return new LineAutomationPolicy(
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getBoolean("auto_command_enabled"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
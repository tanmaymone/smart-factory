package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.LineProcessProfile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LineProcessProfileJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public LineProcessProfileJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LineProcessProfile> find(String siteId, String lineId) {
        String sql =
                """
                SELECT site_id, line_id, process_type, unit_operations, utilities_summary,
                       vessel_constraints, safety_notes, owner_actor_id, updated_at
                  FROM line_process_profile
                 WHERE site_id = :siteId AND line_id = :lineId
                """;
        List<LineProcessProfile> rows =
                jdbc.query(sql, Map.of("siteId", siteId, "lineId", lineId), LineProcessProfileJdbcRepository::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public void upsert(LineProcessProfile profile) {
        String sql =
                """
                INSERT INTO line_process_profile (
                    site_id, line_id, process_type, unit_operations, utilities_summary,
                    vessel_constraints, safety_notes, owner_actor_id, updated_at)
                VALUES (
                    :siteId, :lineId, :processType, :unitOperations, :utilitiesSummary,
                    :vesselConstraints, :safetyNotes, :ownerActorId, :updatedAt)
                ON CONFLICT (site_id, line_id) DO UPDATE SET
                    process_type = EXCLUDED.process_type,
                    unit_operations = EXCLUDED.unit_operations,
                    utilities_summary = EXCLUDED.utilities_summary,
                    vessel_constraints = EXCLUDED.vessel_constraints,
                    safety_notes = EXCLUDED.safety_notes,
                    owner_actor_id = EXCLUDED.owner_actor_id,
                    updated_at = EXCLUDED.updated_at
                """;
        jdbc.update(sql, params(profile));
    }

    private static MapSqlParameterSource params(LineProcessProfile p) {
        return new MapSqlParameterSource()
                .addValue("siteId", p.siteId())
                .addValue("lineId", p.lineId())
                .addValue("processType", p.processType())
                .addValue("unitOperations", p.unitOperations())
                .addValue("utilitiesSummary", p.utilitiesSummary())
                .addValue("vesselConstraints", p.vesselConstraints())
                .addValue("safetyNotes", p.safetyNotes())
                .addValue("ownerActorId", p.ownerActorId())
                .addValue("updatedAt", Timestamp.from(p.updatedAt()));
    }

    private static LineProcessProfile map(ResultSet rs, int rowNum) throws SQLException {
        return new LineProcessProfile(
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("process_type"),
                rs.getString("unit_operations"),
                rs.getString("utilities_summary"),
                rs.getString("vessel_constraints"),
                rs.getString("safety_notes"),
                rs.getString("owner_actor_id"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
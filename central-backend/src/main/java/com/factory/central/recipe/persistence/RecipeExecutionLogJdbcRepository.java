package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.domain.RecipeExecutionOutcome;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RecipeExecutionLogJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public RecipeExecutionLogJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public void insert(RecipeExecutionLog row) {
        jdbc.update(
                """
                INSERT INTO recipe_execution_log (
                    id, recipe_id, recipe_version_id, live_epoch, site_id, line_id,
                    triggered_at, input_vector_jsonb, outcome, detail, command_id)
                VALUES (
                    :id, :recipeId, :recipeVersionId, :liveEpoch, :siteId, :lineId,
                    :triggeredAt, CAST(:inputVector AS jsonb), :outcome, :detail, :commandId)
                """,
                new MapSqlParameterSource()
                        .addValue("id", row.id())
                        .addValue("recipeId", row.recipeId())
                        .addValue("recipeVersionId", row.recipeVersionId())
                        .addValue("liveEpoch", row.liveEpoch())
                        .addValue("siteId", row.siteId())
                        .addValue("lineId", row.lineId())
                        .addValue("triggeredAt", ts(row.triggeredAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                        .addValue("inputVector", jsonb.writeInputVector(row.inputVector()))
                        .addValue("outcome", row.outcome().name())
                        .addValue("detail", row.detail())
                        .addValue("commandId", row.commandId()));
    }

    public Optional<RecipeExecutionLog> findByCommandId(UUID commandId) {
        List<RecipeExecutionLog> rows = jdbc.query(
                """
                SELECT id, recipe_id, recipe_version_id, live_epoch, site_id, line_id,
                       triggered_at, input_vector_jsonb, outcome, detail, command_id
                  FROM recipe_execution_log
                 WHERE command_id = :commandId
                """,
                Map.of("commandId", commandId),
                this::mapRow);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<RecipeExecutionLog> listByRecipe(UUID recipeId, String outcome, int limit, int offset) {
        String sql =
                """
                SELECT id, recipe_id, recipe_version_id, live_epoch, site_id, line_id,
                       triggered_at, input_vector_jsonb, outcome, detail, command_id
                  FROM recipe_execution_log
                 WHERE recipe_id = :recipeId
                """
                        + (outcome == null ? "" : " AND outcome = :outcome")
                        + " ORDER BY triggered_at DESC, id DESC LIMIT :limit OFFSET :offset";
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("recipeId", recipeId)
                .addValue("limit", limit)
                .addValue("offset", offset);
        if (outcome != null) {
            params.addValue("outcome", outcome);
        }
        return jdbc.query(sql, params, this::mapRow);
    }

    public long countByRecipe(UUID recipeId, String outcome) {
        String sql = "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = :recipeId"
                + (outcome == null ? "" : " AND outcome = :outcome");
        MapSqlParameterSource params = new MapSqlParameterSource("recipeId", recipeId);
        if (outcome != null) {
            params.addValue("outcome", outcome);
        }
        Long count = jdbc.queryForObject(sql, params, Long.class);
        return count == null ? 0L : count;
    }

    private RecipeExecutionLog mapRow(ResultSet rs, int rowNum) throws SQLException {
        Timestamp ts = rs.getTimestamp("triggered_at");
        return new RecipeExecutionLog(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_id", UUID.class),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getLong("live_epoch"),
                rs.getString("site_id"),
                rs.getString("line_id"),
                ts == null ? null : ts.toInstant(),
                jsonb.readInputVector(rs.getString("input_vector_jsonb")),
                RecipeExecutionOutcome.valueOf(rs.getString("outcome")),
                rs.getString("detail"),
                rs.getObject("command_id", UUID.class));
    }

    private static OffsetDateTime ts(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

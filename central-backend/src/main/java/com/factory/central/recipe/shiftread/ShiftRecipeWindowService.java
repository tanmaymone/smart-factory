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
    public List<ShiftRecipeSummary> summarize(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRecipes, int maxRows) {
        int cap = Math.max(1, maxRecipes);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("limit", cap);
        List<RecipeRow> recipes = jdbc.query(
                """
                SELECT DISTINCT r.id, r.code, r.live
                  FROM recipe r
                  JOIN recipe_execution_log l ON l.recipe_id = r.id
                 WHERE r.site_id = :siteId AND r.line_id = :lineId
                   AND l.triggered_at >= :from AND l.triggered_at < :to
                 ORDER BY r.code
                 LIMIT :limit
                """,
                params,
                (rs, row) -> new RecipeRow(
                        rs.getObject("id", UUID.class), rs.getString("code"), rs.getBoolean("live")));
        if (recipes.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = recipes.stream().map(RecipeRow::id).toList();
        MapSqlParameterSource outcomeParams = new MapSqlParameterSource()
                .addValue("ids", ids)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("rowLimit", Math.max(1, maxRows));
        Map<UUID, List<OutcomeCount>> outcomes = new HashMap<>();
        jdbc.query(
                """
                SELECT recipe_id, outcome, COUNT(*)::bigint AS cnt
                  FROM recipe_execution_log
                 WHERE recipe_id IN (:ids)
                   AND triggered_at >= :from AND triggered_at < :to
                 GROUP BY recipe_id, outcome
                 ORDER BY recipe_id
                 LIMIT :rowLimit
                """,
                outcomeParams,
                rs -> {
                    while (rs.next()) {
                        UUID recipeId = rs.getObject("recipe_id", UUID.class);
                        outcomes.computeIfAbsent(recipeId, ignored -> new ArrayList<>())
                                .add(new OutcomeCount(rs.getString("outcome"), rs.getLong("cnt")));
                    }
                });
        List<ShiftRecipeSummary> out = new ArrayList<>();
        for (RecipeRow recipe : recipes) {
            out.add(new ShiftRecipeSummary(
                    recipe.id(),
                    recipe.code(),
                    recipe.live(),
                    List.copyOf(outcomes.getOrDefault(recipe.id(), List.of()))));
        }
        return List.copyOf(out);
    }

    private record RecipeRow(UUID id, String code, boolean live) {}
}

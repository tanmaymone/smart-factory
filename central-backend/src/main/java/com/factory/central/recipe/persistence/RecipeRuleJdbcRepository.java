package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RecipeRuleJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public RecipeRuleJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public List<RecipeRule> listByVersion(UUID recipeVersionId) {
        return jdbc.query(
                """
                SELECT id, recipe_version_id, phase_id, rule_key, name, priority, execution_mode,
                       condition_jsonb, action_jsonb, dwell_seconds, cooldown_seconds,
                       max_delta_per_command, max_auto_commands_per_hour, max_auto_commands_per_batch,
                       owner_actor_id, enabled
                  FROM recipe_rule
                 WHERE recipe_version_id = :versionId
                 ORDER BY priority ASC, rule_key ASC
                """,
                Map.of("versionId", recipeVersionId),
                this::map);
    }

    public List<RecipeRule> listEnabledForVersion(UUID recipeVersionId) {
        return jdbc.query(
                """
                SELECT id, recipe_version_id, phase_id, rule_key, name, priority, execution_mode,
                       condition_jsonb, action_jsonb, dwell_seconds, cooldown_seconds,
                       max_delta_per_command, max_auto_commands_per_hour, max_auto_commands_per_batch,
                       owner_actor_id, enabled
                  FROM recipe_rule
                 WHERE recipe_version_id = :versionId AND enabled = TRUE
                 ORDER BY priority ASC, rule_key ASC
                """,
                Map.of("versionId", recipeVersionId),
                this::map);
    }

    public Optional<RecipeRule> findById(UUID ruleId) {
        List<RecipeRule> rows = jdbc.query(
                select() + " WHERE id = :id",
                Map.of("id", ruleId),
                this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<RecipeRule> findByIdAndVersion(UUID ruleId, UUID versionId) {
        List<RecipeRule> rows = jdbc.query(
                select() + " WHERE id = :id AND recipe_version_id = :versionId",
                Map.of("id", ruleId, "versionId", versionId),
                this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<RecipeRule> listAllForRecipe(UUID recipeId) {
        return jdbc.query(
                """
                SELECT rr.id, rr.recipe_version_id, rr.phase_id, rr.rule_key, rr.name, rr.priority, rr.execution_mode,
                       rr.condition_jsonb, rr.action_jsonb, rr.dwell_seconds, rr.cooldown_seconds,
                       rr.max_delta_per_command, rr.max_auto_commands_per_hour, rr.max_auto_commands_per_batch,
                       rr.owner_actor_id, rr.enabled
                  FROM recipe_rule rr
                  JOIN recipe_version rv ON rv.id = rr.recipe_version_id
                 WHERE rv.recipe_id = :recipeId
                """,
                Map.of("recipeId", recipeId),
                this::map);
    }

    public int countByVersion(UUID recipeVersionId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule WHERE recipe_version_id = :versionId",
                Map.of("versionId", recipeVersionId),
                Integer.class);
        return n == null ? 0 : n;
    }

    public boolean phaseReferenced(UUID phaseId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule WHERE phase_id = :phaseId",
                Map.of("phaseId", phaseId),
                Integer.class);
        return n != null && n > 0;
    }

    public void insert(RecipeRule rule) {
        jdbc.update(
                """
                INSERT INTO recipe_rule (
                    id, recipe_version_id, phase_id, rule_key, name, priority, execution_mode,
                    condition_jsonb, action_jsonb, dwell_seconds, cooldown_seconds,
                    max_delta_per_command, max_auto_commands_per_hour, max_auto_commands_per_batch,
                    owner_actor_id, enabled)
                VALUES (
                    :id, :versionId, :phaseId, :ruleKey, :name, :priority, :mode,
                    :condition::jsonb, :action::jsonb, :dwell, :cooldown,
                    :maxDelta, :maxHour, :maxBatch, :owner, :enabled)
                """,
                params(rule));
    }

    public void update(RecipeRule rule) {
        jdbc.update(
                """
                UPDATE recipe_rule SET phase_id = :phaseId, rule_key = :ruleKey, name = :name, priority = :priority,
                       execution_mode = :mode, condition_jsonb = :condition::jsonb, action_jsonb = :action::jsonb,
                       dwell_seconds = :dwell, cooldown_seconds = :cooldown,
                       max_delta_per_command = :maxDelta, max_auto_commands_per_hour = :maxHour,
                       max_auto_commands_per_batch = :maxBatch, owner_actor_id = :owner, enabled = :enabled
                 WHERE id = :id AND recipe_version_id = :versionId
                """,
                params(rule));
    }

    public int delete(UUID ruleId, UUID versionId) {
        return jdbc.update(
                "DELETE FROM recipe_rule WHERE id = :id AND recipe_version_id = :versionId",
                Map.of("id", ruleId, "versionId", versionId));
    }

    private MapSqlParameterSource params(RecipeRule rule) {
        return new MapSqlParameterSource()
                .addValue("id", rule.id())
                .addValue("versionId", rule.recipeVersionId())
                .addValue("phaseId", rule.phaseId())
                .addValue("ruleKey", rule.ruleKey())
                .addValue("name", rule.name())
                .addValue("priority", rule.priority())
                .addValue("mode", rule.executionMode().name())
                .addValue("condition", jsonb.writeRuleCondition(rule.condition()))
                .addValue("action", jsonb.writeRuleAction(rule.action()))
                .addValue("dwell", rule.dwellSeconds())
                .addValue("cooldown", rule.cooldownSeconds())
                .addValue("maxDelta", rule.maxDeltaPerCommand())
                .addValue("maxHour", rule.maxAutoCommandsPerHour())
                .addValue("maxBatch", rule.maxAutoCommandsPerBatch())
                .addValue("owner", rule.ownerActorId())
                .addValue("enabled", rule.enabled());
    }

    private static String select() {
        return """
                SELECT id, recipe_version_id, phase_id, rule_key, name, priority, execution_mode,
                       condition_jsonb, action_jsonb, dwell_seconds, cooldown_seconds,
                       max_delta_per_command, max_auto_commands_per_hour, max_auto_commands_per_batch,
                       owner_actor_id, enabled
                  FROM recipe_rule
                """;
    }

    private RecipeRule map(ResultSet rs, int rowNum) throws SQLException {
        RuleCondition condition = jsonb.readRuleCondition(rs.getString("condition_jsonb"));
        RuleAction action = jsonb.readRuleAction(rs.getString("action_jsonb"));
        return new RecipeRule(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getObject("phase_id", UUID.class),
                rs.getString("rule_key"),
                rs.getString("name"),
                rs.getInt("priority"),
                RuleExecutionMode.valueOf(rs.getString("execution_mode")),
                condition,
                action,
                rs.getInt("dwell_seconds"),
                rs.getInt("cooldown_seconds"),
                (Double) rs.getObject("max_delta_per_command"),
                (Integer) rs.getObject("max_auto_commands_per_hour"),
                (Integer) rs.getObject("max_auto_commands_per_batch"),
                rs.getString("owner_actor_id"),
                rs.getBoolean("enabled"));
    }
}
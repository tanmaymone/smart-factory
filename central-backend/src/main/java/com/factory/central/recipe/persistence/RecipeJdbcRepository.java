package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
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
public class RecipeJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public RecipeJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public void insertRecipe(Recipe recipe) {
        jdbc.update(
                """
                INSERT INTO recipe (
                    id, site_id, line_id, code, name, description, owner_actor_id, created_at,
                    live, live_version_id, live_epoch, consecutive_auto_failures)
                VALUES (
                    :id, :siteId, :lineId, :code, :name, :description, :ownerActorId, :createdAt,
                    FALSE, NULL, 0, 0)
                """,
                recipeParams(recipe));
    }

    public Optional<Recipe> findRecipe(UUID recipeId) {
        return queryRecipe("id = :id", Map.of("id", recipeId));
    }

    public Optional<Recipe> lockRecipeForUpdate(UUID recipeId) {
        return queryRecipe("id = :id FOR UPDATE", Map.of("id", recipeId));
    }

    public Optional<Recipe> lockRecipeForShare(UUID recipeId) {
        return queryRecipe("id = :id FOR SHARE", Map.of("id", recipeId));
    }

    public List<Recipe> listBySiteLine(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at,
                       live, live_version_id, live_epoch, live_changed_by, live_changed_at,
                       not_live_reason, consecutive_auto_failures
                  FROM recipe
                 WHERE site_id = :siteId AND line_id = :lineId
                 ORDER BY code
                """,
                Map.of("siteId", siteId, "lineId", lineId),
                this::mapRecipe);
    }

    public List<Recipe> listLiveBySiteLine(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at,
                       live, live_version_id, live_epoch, live_changed_by, live_changed_at,
                       not_live_reason, consecutive_auto_failures
                  FROM recipe
                 WHERE site_id = :siteId AND line_id = :lineId AND live = TRUE
                 ORDER BY code
                """,
                Map.of("siteId", siteId, "lineId", lineId),
                this::mapRecipe);
    }

    public List<Recipe> listAllLive() {
        return jdbc.query(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at,
                       live, live_version_id, live_epoch, live_changed_by, live_changed_at,
                       not_live_reason, consecutive_auto_failures
                  FROM recipe
                 WHERE live = TRUE
                """,
                Map.of(),
                this::mapRecipe);
    }

    public void updateHeader(UUID recipeId, String name, String description) {
        jdbc.update(
                "UPDATE recipe SET name = :name, description = :description WHERE id = :id",
                new MapSqlParameterSource()
                        .addValue("id", recipeId)
                        .addValue("name", name)
                        .addValue("description", description));
    }

    public int setLive(
            UUID recipeId,
            UUID liveVersionId,
            long liveEpoch,
            String actorId,
            Instant changedAt) {
        return jdbc.update(
                """
                UPDATE recipe
                   SET live = TRUE,
                       live_version_id = :liveVersionId,
                       live_epoch = :liveEpoch,
                       not_live_reason = NULL,
                       consecutive_auto_failures = 0,
                       live_changed_by = :actorId,
                       live_changed_at = :changedAt
                 WHERE id = :id
                """,
                new MapSqlParameterSource()
                        .addValue("id", recipeId)
                        .addValue("liveVersionId", liveVersionId)
                        .addValue("liveEpoch", liveEpoch)
                        .addValue("actorId", actorId)
                        .addValue("changedAt", ts(changedAt), Types.TIMESTAMP_WITH_TIMEZONE));
    }

    public int clearLive(UUID recipeId, String reason, String actorId, Instant changedAt) {
        return jdbc.update(
                """
                UPDATE recipe
                   SET live = FALSE,
                       live_version_id = NULL,
                       not_live_reason = :reason,
                       live_changed_by = :actorId,
                       live_changed_at = :changedAt
                 WHERE id = :id
                """,
                new MapSqlParameterSource()
                        .addValue("id", recipeId)
                        .addValue("reason", reason)
                        .addValue("actorId", actorId)
                        .addValue("changedAt", ts(changedAt), Types.TIMESTAMP_WITH_TIMEZONE));
    }

    public int incrementFailures(UUID recipeId) {
        return jdbc.update(
                """
                UPDATE recipe
                   SET consecutive_auto_failures = consecutive_auto_failures + 1
                 WHERE id = :id
                """,
                Map.of("id", recipeId));
    }

    public int resetFailures(UUID recipeId) {
        return jdbc.update(
                "UPDATE recipe SET consecutive_auto_failures = 0 WHERE id = :id", Map.of("id", recipeId));
    }

    public void insertVersion(RecipeVersion version) {
        jdbc.update(
                """
                INSERT INTO recipe_version (
                    id, recipe_id, version_number, status, condition_jsonb, action_jsonb,
                    dwell_seconds, cooldown_seconds, max_delta_per_command, config_hash,
                    created_by, created_at, approved_by, approved_at)
                VALUES (
                    :id, :recipeId, :versionNumber, :status,
                    CAST(:conditionJson AS jsonb), CAST(:actionJson AS jsonb),
                    :dwellSeconds, :cooldownSeconds, :maxDelta, :configHash,
                    :createdBy, :createdAt, :approvedBy, :approvedAt)
                """,
                versionParams(version));
    }

    public Optional<RecipeVersion> findVersion(UUID versionId) {
        return queryVersion("id = :id", Map.of("id", versionId));
    }

    public Optional<RecipeVersion> lockVersionForUpdate(UUID versionId) {
        return queryVersion("id = :id FOR UPDATE", Map.of("id", versionId));
    }

    public List<RecipeVersion> listVersions(UUID recipeId) {
        return jdbc.query(
                """
                SELECT id, recipe_id, version_number, status, condition_jsonb, action_jsonb,
                       dwell_seconds, cooldown_seconds, max_delta_per_command, config_hash,
                       created_by, created_at, approved_by, approved_at
                  FROM recipe_version
                 WHERE recipe_id = :recipeId
                 ORDER BY version_number DESC
                """,
                Map.of("recipeId", recipeId),
                this::mapVersion);
    }

    public Optional<RecipeVersion> findApproved(UUID recipeId) {
        return queryVersion("recipe_id = :recipeId AND status = 'APPROVED'", Map.of("recipeId", recipeId));
    }

    public Optional<RecipeVersion> findDraft(UUID recipeId) {
        return queryVersion("recipe_id = :recipeId AND status = 'DRAFT'", Map.of("recipeId", recipeId));
    }

    public int maxVersionNumber(UUID recipeId) {
        Integer max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) FROM recipe_version WHERE recipe_id = :recipeId",
                Map.of("recipeId", recipeId),
                Integer.class);
        return max == null ? 0 : max;
    }

    public int updateDraft(RecipeVersion version) {
        return jdbc.update(
                """
                UPDATE recipe_version
                   SET condition_jsonb = CAST(:conditionJson AS jsonb),
                       action_jsonb = CAST(:actionJson AS jsonb),
                       dwell_seconds = :dwellSeconds,
                       cooldown_seconds = :cooldownSeconds,
                       max_delta_per_command = :maxDelta
                 WHERE id = :id AND status = 'DRAFT'
                """,
                versionParams(version));
    }

    public int approveDraft(UUID versionId, String approvedBy, Instant approvedAt, String configHash) {
        return jdbc.update(
                """
                UPDATE recipe_version
                   SET status = 'APPROVED',
                       approved_by = :approvedBy,
                       approved_at = :approvedAt,
                       config_hash = :configHash
                 WHERE id = :id AND status = 'DRAFT'
                """,
                new MapSqlParameterSource()
                        .addValue("id", versionId)
                        .addValue("approvedBy", approvedBy)
                        .addValue("approvedAt", ts(approvedAt), Types.TIMESTAMP_WITH_TIMEZONE)
                        .addValue("configHash", configHash));
    }

    public int archiveVersion(UUID versionId) {
        return jdbc.update(
                "UPDATE recipe_version SET status = 'ARCHIVED' WHERE id = :id AND status IN ('DRAFT', 'APPROVED')",
                Map.of("id", versionId));
    }

    public long countByScope(String siteId, String lineId) {
        String sql = lineId == null
                ? "SELECT COUNT(*) FROM recipe WHERE site_id = :siteId"
                : "SELECT COUNT(*) FROM recipe WHERE site_id = :siteId AND line_id = :lineId";
        MapSqlParameterSource params = new MapSqlParameterSource("siteId", siteId);
        if (lineId != null) {
            params.addValue("lineId", lineId);
        }
        Long count = jdbc.queryForObject(sql, params, Long.class);
        return count == null ? 0L : count;
    }

    public void enableScopeDelete() {
        jdbc.getJdbcTemplate()
                .queryForObject("SELECT set_config(?, ?, true)", String.class, "smartfactory.recipe_scope_delete", "on");
    }

    public void purgeScope(String siteId, String lineId) {
        enableScopeDelete();
        MapSqlParameterSource params = new MapSqlParameterSource("siteId", siteId);
        String lineFilter = "";
        if (lineId != null) {
            params.addValue("lineId", lineId);
            lineFilter = " AND line_id = :lineId";
        }
        jdbc.update(
                "UPDATE recipe SET live = FALSE, live_version_id = NULL WHERE site_id = :siteId" + lineFilter,
                params);
        jdbc.update(
                "DELETE FROM recipe_execution_log WHERE site_id = :siteId" + lineFilter, params);
        jdbc.update(
                """
                DELETE FROM recipe_version
                 WHERE recipe_id IN (SELECT id FROM recipe WHERE site_id = :siteId"""
                        + lineFilter
                        + ")",
                params);
        jdbc.update("DELETE FROM recipe WHERE site_id = :siteId" + lineFilter, params);
    }

    private Optional<Recipe> queryRecipe(String where, Map<String, ?> params) {
        List<Recipe> rows = jdbc.query(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at,
                       live, live_version_id, live_epoch, live_changed_by, live_changed_at,
                       not_live_reason, consecutive_auto_failures
                  FROM recipe WHERE """
                        + " "
                        + where,
                params,
                this::mapRecipe);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private Optional<RecipeVersion> queryVersion(String where, Map<String, ?> params) {
        List<RecipeVersion> rows = jdbc.query(
                """
                SELECT id, recipe_id, version_number, status, condition_jsonb, action_jsonb,
                       dwell_seconds, cooldown_seconds, max_delta_per_command, config_hash,
                       created_by, created_at, approved_by, approved_at
                  FROM recipe_version WHERE """
                        + " "
                        + where,
                params,
                this::mapVersion);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private Recipe mapRecipe(ResultSet rs, int rowNum) throws SQLException {
        return new Recipe(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("owner_actor_id"),
                instant(rs, "created_at"),
                rs.getBoolean("live"),
                rs.getObject("live_version_id", UUID.class),
                rs.getLong("live_epoch"),
                rs.getString("live_changed_by"),
                instant(rs, "live_changed_at"),
                rs.getString("not_live_reason"),
                rs.getInt("consecutive_auto_failures"));
    }

    private RecipeVersion mapVersion(ResultSet rs, int rowNum) throws SQLException {
        Double maxDelta = rs.getObject("max_delta_per_command") == null ? null : rs.getDouble("max_delta_per_command");
        return new RecipeVersion(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_id", UUID.class),
                rs.getInt("version_number"),
                RecipeVersionStatus.valueOf(rs.getString("status")),
                jsonb.readCondition(rs.getString("condition_jsonb")),
                jsonb.readAction(rs.getString("action_jsonb")),
                rs.getInt("dwell_seconds"),
                rs.getInt("cooldown_seconds"),
                maxDelta,
                rs.getString("config_hash"),
                rs.getString("created_by"),
                instant(rs, "created_at"),
                rs.getString("approved_by"),
                instant(rs, "approved_at"));
    }

    private MapSqlParameterSource recipeParams(Recipe recipe) {
        return new MapSqlParameterSource()
                .addValue("id", recipe.id())
                .addValue("siteId", recipe.siteId())
                .addValue("lineId", recipe.lineId())
                .addValue("code", recipe.code())
                .addValue("name", recipe.name())
                .addValue("description", recipe.description())
                .addValue("ownerActorId", recipe.ownerActorId())
                .addValue("createdAt", ts(recipe.createdAt()), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private MapSqlParameterSource versionParams(RecipeVersion version) {
        return new MapSqlParameterSource()
                .addValue("id", version.id())
                .addValue("recipeId", version.recipeId())
                .addValue("versionNumber", version.versionNumber())
                .addValue("status", version.status().name())
                .addValue("conditionJson", jsonb.writeCondition(version.condition()))
                .addValue("actionJson", jsonb.writeAction(version.action()))
                .addValue("dwellSeconds", version.dwellSeconds())
                .addValue("cooldownSeconds", version.cooldownSeconds())
                .addValue("maxDelta", version.maxDeltaPerCommand())
                .addValue("configHash", version.configHash())
                .addValue("createdBy", version.createdBy())
                .addValue("createdAt", ts(version.createdAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("approvedBy", version.approvedBy())
                .addValue(
                        "approvedAt",
                        version.approvedAt() == null ? null : ts(version.approvedAt()),
                        Types.TIMESTAMP_WITH_TIMEZONE);
    }

    private static OffsetDateTime ts(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }
}

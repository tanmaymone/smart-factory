package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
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

    public Optional<Recipe> findRecipe(UUID recipeId) {
        return queryRecipe("id = :id", Map.of("id", recipeId));
    }

    public Optional<Recipe> lockRecipeForUpdate(UUID recipeId) {
        return queryRecipe("id = :id FOR UPDATE", Map.of("id", recipeId));
    }

    public Optional<Recipe> lockRecipeForUpdateBySiteLineCode(String siteId, String lineId, String code) {
        return queryRecipe(
                "site_id = :siteId AND line_id = :lineId AND code = :code FOR UPDATE",
                Map.of("siteId", siteId.trim(), "lineId", lineId.trim(), "code", code.trim()));
    }

    /** @return true when a new row was inserted */
    public boolean insertRecipeOnConflictDoNothing(Recipe recipe) {
        int updated = jdbc.update(
                """
                INSERT INTO recipe (id, site_id, line_id, code, name, description, owner_actor_id, created_at)
                VALUES (:id, :siteId, :lineId, :code, :name, :description, :ownerActorId, :createdAt)
                ON CONFLICT (site_id, line_id, code) DO NOTHING
                """,
                recipeParams(recipe));
        return updated > 0;
    }

    public List<RecipeVersion> lockAllDraftVersionsForRecipeForUpdate(UUID recipeId) {
        List<UUID> ids = jdbc.query(
                """
                SELECT id FROM recipe_version
                 WHERE recipe_id = :recipeId AND status = 'DRAFT'
                 ORDER BY version_number DESC
                 FOR UPDATE
                """,
                Map.of("recipeId", recipeId),
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        if (ids.isEmpty()) {
            return List.of();
        }
        return ids.stream()
                .map(id -> lockVersionForUpdate(id).orElseThrow())
                .toList();
    }

    public Optional<RecipeVersion> lockLatestVersionForRecipeForUpdate(UUID recipeId) {
        List<UUID> ids = jdbc.query(
                """
                SELECT id FROM recipe_version
                 WHERE recipe_id = :recipeId
                 ORDER BY version_number DESC
                 LIMIT 1
                 FOR UPDATE
                """,
                Map.of("recipeId", recipeId),
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        return lockVersionForUpdate(ids.getFirst());
    }

    public List<RecipeVersion> listDraftVersionsForRecipe(UUID recipeId) {
        return jdbc.query(
                """
                SELECT id, recipe_id, version_number, status, product_family, cqa_jsonb, failure_modes_jsonb,
                       config_hash, created_by, created_at, approved_by, approved_at
                  FROM recipe_version
                 WHERE recipe_id = :recipeId AND status = 'DRAFT'
                 ORDER BY version_number DESC
                """,
                Map.of("recipeId", recipeId),
                this::mapVersion);
    }

    public Optional<Recipe> findRecipeBySiteLineCode(String siteId, String lineId, String code) {
        return queryRecipe(
                "site_id = :siteId AND line_id = :lineId AND code = :code",
                Map.of("siteId", siteId.trim(), "lineId", lineId.trim(), "code", code.trim()));
    }

    public Optional<RecipeVersion> lockFirstDraftVersionForRecipeForUpdate(UUID recipeId) {
        List<UUID> ids = jdbc.query(
                """
                SELECT id FROM recipe_version
                 WHERE recipe_id = :recipeId AND status = 'DRAFT'
                 ORDER BY version_number ASC
                 LIMIT 1
                """,
                Map.of("recipeId", recipeId),
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        return lockVersionForUpdate(ids.getFirst());
    }

    public List<Recipe> listRecipes(String siteId, String lineId) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at
                  FROM recipe WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
        sql.append(" ORDER BY code");
        return jdbc.query(sql.toString(), params, RecipeJdbcRepository::mapRecipe);
    }

    public void insertRecipe(Recipe recipe) {
        jdbc.update(
                """
                INSERT INTO recipe (id, site_id, line_id, code, name, description, owner_actor_id, created_at)
                VALUES (:id, :siteId, :lineId, :code, :name, :description, :ownerActorId, :createdAt)
                """,
                recipeParams(recipe));
    }

    public void updateRecipeMeta(UUID id, String name, String description) {
        jdbc.update(
                "UPDATE recipe SET name = :name, description = :description WHERE id = :id",
                Map.of("id", id, "name", name, "description", description));
    }

    public int nextVersionNumber(UUID recipeId) {
        Integer n = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) + 1 FROM recipe_version WHERE recipe_id = :recipeId",
                Map.of("recipeId", recipeId),
                Integer.class);
        return n == null ? 1 : n;
    }

    public void insertVersion(RecipeVersion version) {
        jdbc.update(
                """
                INSERT INTO recipe_version (
                    id, recipe_id, version_number, status, product_family, cqa_jsonb, failure_modes_jsonb,
                    config_hash, created_by, created_at, approved_by, approved_at)
                VALUES (
                    :id, :recipeId, :versionNumber, :status, :productFamily, :cqa::jsonb, :failureModes::jsonb,
                    :configHash, :createdBy, :createdAt, :approvedBy, :approvedAt)
                """,
                versionParams(version));
    }

    public Optional<RecipeVersion> findVersion(UUID versionId) {
        return queryVersion("id = :id", Map.of("id", versionId));
    }

    public Optional<RecipeVersion> lockVersionForUpdate(UUID versionId) {
        return queryVersion("id = :id FOR UPDATE", Map.of("id", versionId));
    }

    public Optional<RecipeVersion> lockVersionForShare(UUID versionId) {
        return queryVersion("id = :id FOR SHARE", Map.of("id", versionId));
    }

    public List<RecipeVersion> listVersions(UUID recipeId) {
        return jdbc.query(
                """
                SELECT id, recipe_id, version_number, status, product_family, cqa_jsonb, failure_modes_jsonb,
                       config_hash, created_by, created_at, approved_by, approved_at
                  FROM recipe_version WHERE recipe_id = :recipeId
                 ORDER BY version_number DESC
                """,
                Map.of("recipeId", recipeId),
                this::mapVersion);
    }

    public void updateVersionDraft(RecipeVersion version) {
        jdbc.update(
                """
                UPDATE recipe_version SET product_family = :productFamily, cqa_jsonb = :cqa::jsonb,
                       failure_modes_jsonb = :failureModes::jsonb
                 WHERE id = :id
                """,
                new MapSqlParameterSource()
                        .addValue("id", version.id())
                        .addValue("productFamily", version.productFamily())
                        .addValue("cqa", jsonb.writeCqa(version.cqa()))
                        .addValue("failureModes", jsonb.writeFailureModes(version.failureModes())));
    }

    public int approveVersion(UUID versionId, String configHash, String approvedBy, Instant approvedAt) {
        return jdbc.update(
                """
                UPDATE recipe_version SET status = 'APPROVED', config_hash = :configHash,
                       approved_by = :approvedBy, approved_at = :approvedAt
                 WHERE id = :id AND status = 'DRAFT'
                """,
                Map.of(
                        "id",
                        versionId,
                        "configHash",
                        configHash,
                        "approvedBy",
                        approvedBy,
                        "approvedAt",
                        Timestamp.from(approvedAt)));
    }

    public void archiveVersion(UUID versionId) {
        jdbc.update("UPDATE recipe_version SET status = 'ARCHIVED' WHERE id = :id", Map.of("id", versionId));
    }

    public List<RecipePhase> listPhases(UUID versionId) {
        return jdbc.query(
                """
                SELECT id, recipe_version_id, sequence_order, phase_code, name, phase_objective,
                       entry_criteria, exit_criteria, target_duration_sec, max_duration_sec,
                       target_setpoints_jsonb, allowed_manipulated_tags
                  FROM recipe_phase WHERE recipe_version_id = :versionId
                 ORDER BY sequence_order ASC
                """,
                Map.of("versionId", versionId),
                this::mapPhase);
    }

    public void insertPhase(RecipePhase phase) {
        jdbc.update(
                """
                INSERT INTO recipe_phase (
                    id, recipe_version_id, sequence_order, phase_code, name, phase_objective,
                    entry_criteria, exit_criteria, target_duration_sec, max_duration_sec,
                    target_setpoints_jsonb, allowed_manipulated_tags)
                VALUES (
                    :id, :versionId, :sequenceOrder, :phaseCode, :name, :phaseObjective,
                    :entryCriteria, :exitCriteria, :targetDurationSec, :maxDurationSec,
                    :targetSetpoints::jsonb, :allowedTags)
                """,
                phaseParams(phase));
    }

    public void updatePhase(RecipePhase phase) {
        jdbc.update(
                """
                UPDATE recipe_phase SET sequence_order = :sequenceOrder, phase_code = :phaseCode, name = :name,
                       phase_objective = :phaseObjective, entry_criteria = :entryCriteria,
                       exit_criteria = :exitCriteria, target_duration_sec = :targetDurationSec,
                       max_duration_sec = :maxDurationSec, target_setpoints_jsonb = :targetSetpoints::jsonb,
                       allowed_manipulated_tags = :allowedTags
                 WHERE id = :id AND recipe_version_id = :versionId
                """,
                phaseParams(phase));
    }

    public void deletePhase(UUID phaseId) {
        jdbc.update("DELETE FROM recipe_phase WHERE id = :id", Map.of("id", phaseId));
    }

    public void deletePhasesForVersion(UUID versionId) {
        jdbc.update("DELETE FROM recipe_phase WHERE recipe_version_id = :versionId", Map.of("versionId", versionId));
    }

    public Optional<RecipePhase> findPhase(UUID phaseId) {
        List<RecipePhase> rows = jdbc.query(
                """
                SELECT id, recipe_version_id, sequence_order, phase_code, name, phase_objective,
                       entry_criteria, exit_criteria, target_duration_sec, max_duration_sec,
                       target_setpoints_jsonb, allowed_manipulated_tags
                  FROM recipe_phase WHERE id = :id
                """,
                Map.of("id", phaseId),
                this::mapPhase);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private Optional<Recipe> queryRecipe(String where, Map<String, ?> params) {
        List<Recipe> rows = jdbc.query(
                """
                SELECT id, site_id, line_id, code, name, description, owner_actor_id, created_at
                  FROM recipe WHERE """
                        + " "
                        + where,
                params,
                RecipeJdbcRepository::mapRecipe);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private Optional<RecipeVersion> queryVersion(String where, Map<String, ?> params) {
        List<RecipeVersion> rows = jdbc.query(
                """
                SELECT id, recipe_id, version_number, status, product_family, cqa_jsonb, failure_modes_jsonb,
                       config_hash, created_by, created_at, approved_by, approved_at
                  FROM recipe_version WHERE """
                        + " "
                        + where,
                params,
                this::mapVersion);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static MapSqlParameterSource recipeParams(Recipe r) {
        return new MapSqlParameterSource()
                .addValue("id", r.id())
                .addValue("siteId", r.siteId())
                .addValue("lineId", r.lineId())
                .addValue("code", r.code())
                .addValue("name", r.name())
                .addValue("description", r.description())
                .addValue("ownerActorId", r.ownerActorId())
                .addValue("createdAt", Timestamp.from(r.createdAt()));
    }

    private MapSqlParameterSource versionParams(RecipeVersion v) {
        return new MapSqlParameterSource()
                .addValue("id", v.id())
                .addValue("recipeId", v.recipeId())
                .addValue("versionNumber", v.versionNumber())
                .addValue("status", v.status().name())
                .addValue("productFamily", v.productFamily())
                .addValue("cqa", jsonb.writeCqa(v.cqa()))
                .addValue("failureModes", jsonb.writeFailureModes(v.failureModes()))
                .addValue("configHash", v.configHash())
                .addValue("createdBy", v.createdBy())
                .addValue("createdAt", Timestamp.from(v.createdAt()))
                .addValue("approvedBy", v.approvedBy())
                .addValue("approvedAt", v.approvedAt() == null ? null : Timestamp.from(v.approvedAt()));
    }

    private MapSqlParameterSource phaseParams(RecipePhase p) {
        return new MapSqlParameterSource()
                .addValue("id", p.id())
                .addValue("versionId", p.recipeVersionId())
                .addValue("sequenceOrder", p.sequenceOrder())
                .addValue("phaseCode", p.phaseCode())
                .addValue("name", p.name())
                .addValue("phaseObjective", p.phaseObjective())
                .addValue("entryCriteria", p.entryCriteria())
                .addValue("exitCriteria", p.exitCriteria())
                .addValue("targetDurationSec", p.targetDurationSec())
                .addValue("maxDurationSec", p.maxDurationSec())
                .addValue("targetSetpoints", jsonb.writeSetpoints(p.targetSetpoints()))
                .addValue("allowedTags", jsonb.toPgTextArray(p.allowedManipulatedTags()));
    }

    private static Recipe mapRecipe(ResultSet rs, int rowNum) throws SQLException {
        return new Recipe(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("owner_actor_id"),
                rs.getTimestamp("created_at").toInstant());
    }

    private RecipeVersion mapVersion(ResultSet rs, int rowNum) throws SQLException {
        Timestamp approvedAt = rs.getTimestamp("approved_at");
        return new RecipeVersion(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_id", UUID.class),
                rs.getInt("version_number"),
                RecipeVersionStatus.valueOf(rs.getString("status")),
                rs.getString("product_family"),
                jsonb.readCqa(rs.getString("cqa_jsonb")),
                jsonb.readFailureModes(rs.getString("failure_modes_jsonb")),
                rs.getString("config_hash"),
                rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("approved_by"),
                approvedAt == null ? null : approvedAt.toInstant());
    }

    private RecipePhase mapPhase(ResultSet rs, int rowNum) throws SQLException {
        Array tags = rs.getArray("allowed_manipulated_tags");
        return new RecipePhase(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getInt("sequence_order"),
                rs.getString("phase_code"),
                rs.getString("name"),
                rs.getString("phase_objective"),
                rs.getString("entry_criteria"),
                rs.getString("exit_criteria"),
                (Integer) rs.getObject("target_duration_sec"),
                (Integer) rs.getObject("max_duration_sec"),
                jsonb.readSetpoints(rs.getString("target_setpoints_jsonb")),
                jsonb.fromPgTextArray(tags == null ? null : (String[]) tags.getArray()));
    }
}
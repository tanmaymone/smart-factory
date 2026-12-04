package com.factory.central.batchai.persistence;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

@Repository
public class GoldenBatchProfileJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public GoldenBatchProfileJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(GoldenBatchProfileRow row) {
        String sql =
                """
                INSERT INTO golden_batch_profile (
                    id, recipe_version_id, name, notes, source_batch_ids, envelopes_jsonb,
                    approved_by, approved_at, active, updated_by, updated_at
                ) VALUES (
                    :id, :recipeVersionId, :name, :notes, :sourceBatchIds, CAST(:envelopes AS jsonb),
                    :approvedBy, :approvedAt, :active, :updatedBy, :updatedAt
                )
                """;
        jdbc.update(sql, toParams(row));
    }

    public void updateActiveAndMeta(UUID id, boolean active, String updatedBy, Instant updatedAt) {
        String sql =
                """
                UPDATE golden_batch_profile
                   SET active = :active, updated_by = :updatedBy, updated_at = :updatedAt
                 WHERE id = :id
                """;
        jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("active", active)
                        .addValue("updatedBy", updatedBy)
                        .addValue("updatedAt", Timestamp.from(updatedAt)));
    }

    public int deactivateAllActive(UUID recipeVersionId) {
        String sql =
                """
                UPDATE golden_batch_profile
                   SET active = FALSE
                 WHERE recipe_version_id = :recipeVersionId AND active = TRUE
                """;
        return jdbc.update(sql, new MapSqlParameterSource("recipeVersionId", recipeVersionId));
    }

    public Optional<GoldenBatchProfileRow> findById(UUID id) {
        List<GoldenBatchProfileRow> rows = jdbc.query(
                selectSql() + " WHERE id = :id",
                new MapSqlParameterSource("id", id),
                (rs, rowNum) -> mapRow(rs));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<GoldenBatchProfileRow> findActiveByRecipeVersion(UUID recipeVersionId) {
        List<GoldenBatchProfileRow> rows = jdbc.query(
                selectSql() + " WHERE recipe_version_id = :recipeVersionId AND active = TRUE",
                new MapSqlParameterSource("recipeVersionId", recipeVersionId),
                (rs, rowNum) -> mapRow(rs));
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<GoldenBatchProfileRow> listByRecipeVersion(UUID recipeVersionId, boolean activeOnly) {
        String sql = selectSql() + " WHERE recipe_version_id = :recipeVersionId";
        if (activeOnly) {
            sql += " AND active = TRUE";
        }
        sql += " ORDER BY approved_at DESC, id DESC";
        return jdbc.query(sql, new MapSqlParameterSource("recipeVersionId", recipeVersionId), (rs, rowNum) -> mapRow(rs));
    }

    private static String selectSql() {
        return """
               SELECT id, recipe_version_id, name, notes, source_batch_ids, envelopes_jsonb::text,
                      approved_by, approved_at, active, updated_by, updated_at
                 FROM golden_batch_profile
               """;
    }

    private static MapSqlParameterSource toParams(GoldenBatchProfileRow row) {
        UUID[] sourceArray = row.sourceBatchIds().toArray(new UUID[0]);
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("recipeVersionId", row.recipeVersionId())
                .addValue("name", row.name())
                .addValue("notes", row.notes())
                .addValue("sourceBatchIds", new SqlArrayValue("uuid", sourceArray))
                .addValue("envelopes", row.envelopesJson())
                .addValue("approvedBy", row.approvedBy())
                .addValue("approvedAt", Timestamp.from(row.approvedAt()))
                .addValue("active", row.active())
                .addValue("updatedBy", row.updatedBy())
                .addValue("updatedAt", Timestamp.from(row.updatedAt()));
    }

    private static GoldenBatchProfileRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Array source = rs.getArray("source_batch_ids");
        UUID[] raw = source == null ? new UUID[0] : (UUID[]) source.getArray();
        List<UUID> sources = Arrays.asList(raw);
        return new GoldenBatchProfileRow(
                rs.getObject("id", UUID.class),
                rs.getObject("recipe_version_id", UUID.class),
                rs.getString("name"),
                rs.getString("notes"),
                sources,
                rs.getString("envelopes_jsonb"),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at").toInstant(),
                rs.getBoolean("active"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
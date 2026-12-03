package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.SignalRole;
import com.factory.central.recipe.domain.TagProcessSemantics;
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
public class TagProcessSemanticsJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public TagProcessSemanticsJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public Optional<TagProcessSemantics> findByTagId(UUID tagId) {
        return queryOne("tps.tag_id = :tagId", Map.of("tagId", tagId));
    }

    public List<TagProcessSemantics> listByLine(String siteId, String lineId) {
        String sql = baseSelect() + " WHERE tm.site_id = :siteId AND tm.line_id = :lineId ORDER BY tm.tag_code";
        return jdbc.query(sql, Map.of("siteId", siteId, "lineId", lineId), this::map);
    }

    public void upsert(TagProcessSemantics row) {
        String sql =
                """
                INSERT INTO tag_process_semantics (
                    tag_id, equipment_id, equipment_label, signal_role, control_effects_jsonb,
                    operating_notes, owner_actor_id, updated_at)
                VALUES (
                    :tagId, :equipmentId, :equipmentLabel, :signalRole, :controlEffects::jsonb,
                    :operatingNotes, :ownerActorId, :updatedAt)
                ON CONFLICT (tag_id) DO UPDATE SET
                    equipment_id = EXCLUDED.equipment_id,
                    equipment_label = EXCLUDED.equipment_label,
                    signal_role = EXCLUDED.signal_role,
                    control_effects_jsonb = EXCLUDED.control_effects_jsonb,
                    operating_notes = EXCLUDED.operating_notes,
                    owner_actor_id = EXCLUDED.owner_actor_id,
                    updated_at = EXCLUDED.updated_at
                """;
        jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("tagId", row.tagId())
                        .addValue("equipmentId", row.equipmentId())
                        .addValue("equipmentLabel", row.equipmentLabel())
                        .addValue("signalRole", row.signalRole().name())
                        .addValue("controlEffects", jsonb.writeControlEffects(row.controlEffects()))
                        .addValue("operatingNotes", row.operatingNotes())
                        .addValue("ownerActorId", row.ownerActorId())
                        .addValue("updatedAt", Timestamp.from(row.updatedAt())));
    }

    public boolean delete(UUID tagId) {
        return jdbc.update("DELETE FROM tag_process_semantics WHERE tag_id = :tagId", Map.of("tagId", tagId)) > 0;
    }

    private Optional<TagProcessSemantics> queryOne(String where, Map<String, ?> params) {
        String sql = baseSelect() + " WHERE " + where;
        List<TagProcessSemantics> rows = jdbc.query(sql, params, this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static String baseSelect() {
        return """
                SELECT tps.tag_id, tm.site_id, tm.line_id, tm.tag_code,
                       tps.equipment_id, tps.equipment_label, tps.signal_role,
                       tps.control_effects_jsonb, tps.operating_notes, tps.owner_actor_id, tps.updated_at
                  FROM tag_process_semantics tps
                  JOIN tag_mappings tm ON tm.id = tps.tag_id
                """;
    }

    private TagProcessSemantics map(ResultSet rs, int rowNum) throws SQLException {
        return new TagProcessSemantics(
                rs.getObject("tag_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("tag_code"),
                rs.getObject("equipment_id", UUID.class),
                rs.getString("equipment_label"),
                SignalRole.valueOf(rs.getString("signal_role")),
                jsonb.readControlEffects(rs.getString("control_effects_jsonb")),
                rs.getString("operating_notes"),
                rs.getString("owner_actor_id"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
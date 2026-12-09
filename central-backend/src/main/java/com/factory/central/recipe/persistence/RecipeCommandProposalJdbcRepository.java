package com.factory.central.recipe.persistence;

import com.factory.central.recipe.domain.ProposalStatus;
import com.factory.central.recipe.domain.RecipeCommandProposal;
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
public class RecipeCommandProposalJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final RecipeJsonbCodec jsonb;

    public RecipeCommandProposalJdbcRepository(NamedParameterJdbcTemplate jdbc, RecipeJsonbCodec jsonb) {
        this.jdbc = jdbc;
        this.jsonb = jsonb;
    }

    public Optional<UUID> insertPendingOrEmpty(RecipeCommandProposal proposal) {
        List<UUID> ids = jdbc.query(
                """
                INSERT INTO recipe_command_proposal (
                    id, batch_run_id, recipe_rule_id, phase_id, site_id, line_id, tag_code,
                    proposed_value, reason, trigger_vector_jsonb, status, created_at, expires_at)
                VALUES (
                    :id, :batchId, :ruleId, :phaseId, :siteId, :lineId, :tagCode,
                    :value, :reason, :vector::jsonb, :status, :createdAt, :expiresAt)
                ON CONFLICT (batch_run_id, recipe_rule_id) WHERE status = 'PENDING' DO NOTHING
                RETURNING id
                """,
                new MapSqlParameterSource()
                        .addValue("id", proposal.id())
                        .addValue("batchId", proposal.batchRunId())
                        .addValue("ruleId", proposal.recipeRuleId())
                        .addValue("phaseId", proposal.phaseId())
                        .addValue("siteId", proposal.siteId())
                        .addValue("lineId", proposal.lineId())
                        .addValue("tagCode", proposal.tagCode())
                        .addValue("value", proposal.proposedValue())
                        .addValue("reason", proposal.reason())
                        .addValue("vector", jsonb.writeTriggerVector(proposal.triggerVector()))
                        .addValue("status", ProposalStatus.PENDING.name())
                        .addValue("createdAt", Timestamp.from(proposal.createdAt()))
                        .addValue("expiresAt", Timestamp.from(proposal.expiresAt())),
                (rs, row) -> rs.getObject("id", UUID.class));
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.getFirst());
    }

    public Optional<UUID> findPendingId(UUID batchRunId, UUID recipeRuleId) {
        List<UUID> ids = jdbc.query(
                """
                SELECT id FROM recipe_command_proposal
                 WHERE batch_run_id = :batchId AND recipe_rule_id = :ruleId AND status = 'PENDING'
                """,
                Map.of("batchId", batchRunId, "ruleId", recipeRuleId),
                (rs, row) -> rs.getObject("id", UUID.class));
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.getFirst());
    }

    public Optional<RecipeCommandProposal> findById(UUID proposalId) {
        return queryOne("id = :id", Map.of("id", proposalId));
    }

    public Optional<RecipeCommandProposal> findByIdAndBatch(UUID proposalId, UUID batchRunId) {
        return queryOne("id = :id AND batch_run_id = :batchId", Map.of("id", proposalId, "batchId", batchRunId));
    }

    public List<RecipeCommandProposal> listByBatch(UUID batchRunId, String statusFilter) {
        StringBuilder sql = new StringBuilder(select() + " WHERE batch_run_id = :batchId");
        MapSqlParameterSource params = new MapSqlParameterSource("batchId", batchRunId);
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" AND status = :status");
            params.addValue("status", statusFilter.trim().toUpperCase());
        }
        sql.append(" ORDER BY created_at DESC, id DESC");
        return jdbc.query(sql.toString(), params, this::map);
    }

    public List<RecipeCommandProposal> listExpiredPending(Instant now, int limit) {
        return jdbc.query(
                """
                SELECT id, batch_run_id, recipe_rule_id, phase_id, site_id, line_id, tag_code,
                       proposed_value, reason, trigger_vector_jsonb, status, created_at, expires_at,
                       command_id, reviewed_by, reviewed_at, review_note
                  FROM recipe_command_proposal
                 WHERE status = 'PENDING' AND expires_at <= :now
                 ORDER BY expires_at ASC
                 LIMIT :limit
                """,
                Map.of("now", Timestamp.from(now), "limit", limit),
                this::map);
    }

    public int expirePending(UUID proposalId, Instant now) {
        return jdbc.update(
                """
                UPDATE recipe_command_proposal SET status = 'EXPIRED'
                 WHERE id = :id AND status = 'PENDING' AND expires_at <= :now
                """,
                Map.of("id", proposalId, "now", Timestamp.from(now)));
    }

    public int expireAllPendingForBatch(UUID batchRunId) {
        return jdbc.update(
                """
                UPDATE recipe_command_proposal SET status = 'EXPIRED'
                 WHERE batch_run_id = :batchId AND status = 'PENDING'
                """,
                Map.of("batchId", batchRunId));
    }

    public int rejectPending(
            UUID proposalId, UUID batchRunId, String actorId, Instant now, String reviewNote) {
        return jdbc.update(
                """
                UPDATE recipe_command_proposal
                   SET status = 'REJECTED', reviewed_by = :actorId, reviewed_at = :now, review_note = :note
                 WHERE id = :id AND batch_run_id = :batchId AND status = 'PENDING' AND expires_at > :now
                """,
                Map.of(
                        "id",
                        proposalId,
                        "batchId",
                        batchRunId,
                        "actorId",
                        actorId,
                        "now",
                        Timestamp.from(now),
                        "note",
                        reviewNote));
    }

    public List<RecipeCommandProposal> listAcceptedWithCommandByRuleIds(List<UUID> recipeRuleIds) {
        if (recipeRuleIds == null || recipeRuleIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                select()
                        + """
                 WHERE recipe_rule_id IN (:ruleIds)
                   AND status IN ('ACCEPTED', 'MODIFIED_ACCEPTED')
                   AND command_id IS NOT NULL
                """,
                new MapSqlParameterSource("ruleIds", recipeRuleIds),
                this::map);
    }

    public int claimInTransaction(
            UUID proposalId,
            ProposalStatus status,
            UUID commandId,
            String actorId,
            Instant now) {
        return jdbc.update(
                """
                UPDATE recipe_command_proposal
                   SET status = :status, command_id = :commandId, reviewed_by = :actorId, reviewed_at = :now
                 WHERE id = :id AND status = 'PENDING' AND expires_at > :now
                """,
                Map.of(
                        "id",
                        proposalId,
                        "status",
                        status.name(),
                        "commandId",
                        commandId,
                        "actorId",
                        actorId,
                        "now",
                        Timestamp.from(now)));
    }

    private Optional<RecipeCommandProposal> queryOne(String where, Map<String, ?> params) {
        List<RecipeCommandProposal> rows = jdbc.query(select() + " WHERE " + where, params, this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static String select() {
        return """
                SELECT id, batch_run_id, recipe_rule_id, phase_id, site_id, line_id, tag_code,
                       proposed_value, reason, trigger_vector_jsonb, status, created_at, expires_at,
                       command_id, reviewed_by, reviewed_at, review_note
                  FROM recipe_command_proposal
                """;
    }

    private RecipeCommandProposal map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp reviewedAt = rs.getTimestamp("reviewed_at");
        return new RecipeCommandProposal(
                rs.getObject("id", UUID.class),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("recipe_rule_id", UUID.class),
                rs.getObject("phase_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("tag_code"),
                rs.getString("proposed_value"),
                rs.getString("reason"),
                jsonb.readTriggerVector(rs.getString("trigger_vector_jsonb")),
                ProposalStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(),
                rs.getObject("command_id", UUID.class),
                rs.getString("reviewed_by"),
                reviewedAt == null ? null : reviewedAt.toInstant(),
                rs.getString("review_note"));
    }
}
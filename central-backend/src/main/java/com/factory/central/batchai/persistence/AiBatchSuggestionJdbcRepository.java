package com.factory.central.batchai.persistence;

import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.domain.SuggestionTriggerType;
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
public class AiBatchSuggestionJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public AiBatchSuggestionJdbcRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(AiBatchSuggestionRow row) {
        jdbc.update(
                """
                INSERT INTO ai_batch_suggestion (
                    id, batch_run_id, phase_id, site_id, line_id, trigger_type, model_id, prompt_version,
                    diagnostic_only, context_snapshot_jsonb, summary_text, confidence_score,
                    evidence_cited_jsonb, proposed_actions_jsonb, guardrail_status, status, expires_at, created_at
                ) VALUES (
                    :id, :batchRunId, :phaseId, :siteId, :lineId, :triggerType, :modelId, :promptVersion,
                    :diagnosticOnly, CAST(:contextSnapshot AS jsonb), :summaryText, :confidenceScore,
                    CAST(:evidenceCited AS jsonb), CAST(:proposedActions AS jsonb), :guardrailStatus, :status,
                    :expiresAt, :createdAt
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", row.id())
                        .addValue("batchRunId", row.batchRunId())
                        .addValue("phaseId", row.phaseId())
                        .addValue("siteId", row.siteId())
                        .addValue("lineId", row.lineId())
                        .addValue("triggerType", row.triggerType().name())
                        .addValue("modelId", row.modelId())
                        .addValue("promptVersion", row.promptVersion())
                        .addValue("diagnosticOnly", row.diagnosticOnly())
                        .addValue("contextSnapshot", row.contextSnapshotJson())
                        .addValue("summaryText", row.summaryText())
                        .addValue("confidenceScore", row.confidenceScore())
                        .addValue("evidenceCited", row.evidenceCitedJson())
                        .addValue("proposedActions", row.proposedActionsJson())
                        .addValue("guardrailStatus", row.guardrailStatus().name())
                        .addValue("status", row.status().name())
                        .addValue("expiresAt", Timestamp.from(row.expiresAt()))
                        .addValue("createdAt", Timestamp.from(row.createdAt())));
    }

    public Optional<AiBatchSuggestionRow> findById(UUID id) {
        return queryOne("id = :id", Map.of("id", id));
    }

    public long countByBatch(UUID batchRunId, String statusFilter) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ai_batch_suggestion WHERE batch_run_id = :batchId");
        MapSqlParameterSource params = new MapSqlParameterSource("batchId", batchRunId);
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" AND status = :status");
            params.addValue("status", statusFilter.trim().toUpperCase());
        }
        Long count = jdbc.queryForObject(sql.toString(), params, Long.class);
        return count == null ? 0L : count;
    }

    public List<AiBatchSuggestionRow> listByBatch(UUID batchRunId, String statusFilter, int limit, long offset) {
        StringBuilder sql = new StringBuilder(select() + " WHERE batch_run_id = :batchId");
        MapSqlParameterSource params = new MapSqlParameterSource("batchId", batchRunId);
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" AND status = :status");
            params.addValue("status", statusFilter.trim().toUpperCase());
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        return jdbc.query(sql.toString(), params, this::map);
    }

    public List<AiBatchSuggestionRow> listExpiredPending(Instant now, int limit) {
        return jdbc.query(
                select()
                        + " WHERE status = 'PENDING' AND expires_at <= :now ORDER BY expires_at ASC LIMIT :limit",
                Map.of("now", Timestamp.from(now), "limit", limit),
                this::map);
    }

    public int claimAccepted(
            UUID suggestionId,
            SuggestionStatus status,
            UUID commandId,
            String reviewedBy,
            Instant reviewedAt) {
        return jdbc.update(
                """
                UPDATE ai_batch_suggestion
                   SET status = :status, command_id = :commandId, reviewed_by = :reviewedBy, reviewed_at = :reviewedAt
                 WHERE id = :id AND status = 'PENDING' AND expires_at > :reviewedAt
                """,
                Map.of(
                        "id",
                        suggestionId,
                        "status",
                        status.name(),
                        "commandId",
                        commandId,
                        "reviewedBy",
                        reviewedBy,
                        "reviewedAt",
                        Timestamp.from(reviewedAt)));
    }

    public int dismissPending(
            UUID suggestionId,
            SuggestionDismissalReason reason,
            String reviewNote,
            String reviewedBy,
            Instant reviewedAt) {
        return jdbc.update(
                """
                UPDATE ai_batch_suggestion
                   SET status = 'REJECTED', dismissal_reason = :reason, review_note = :note,
                       reviewed_by = :reviewedBy, reviewed_at = :reviewedAt
                 WHERE id = :id AND status = 'PENDING' AND expires_at > :reviewedAt
                """,
                Map.of(
                        "id",
                        suggestionId,
                        "reason",
                        reason.name(),
                        "note",
                        reviewNote,
                        "reviewedBy",
                        reviewedBy,
                        "reviewedAt",
                        Timestamp.from(reviewedAt)));
    }

    public int expirePending(UUID suggestionId, Instant now) {
        return jdbc.update(
                """
                UPDATE ai_batch_suggestion SET status = 'EXPIRED'
                 WHERE id = :id AND status = 'PENDING' AND expires_at <= :now
                """,
                Map.of("id", suggestionId, "now", Timestamp.from(now)));
    }

    private Optional<AiBatchSuggestionRow> queryOne(String where, Map<String, ?> params) {
        List<AiBatchSuggestionRow> rows = jdbc.query(select() + " WHERE " + where, params, this::map);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static String select() {
        return """
                SELECT id, batch_run_id, phase_id, site_id, line_id, trigger_type, model_id, prompt_version,
                       diagnostic_only, context_snapshot_jsonb::text AS context_snapshot_jsonb,
                       summary_text, confidence_score, evidence_cited_jsonb::text AS evidence_cited_jsonb,
                       proposed_actions_jsonb::text AS proposed_actions_jsonb, guardrail_status, status,
                       expires_at, created_at, command_id, reviewed_by, reviewed_at, dismissal_reason, review_note
                  FROM ai_batch_suggestion
                """;
    }

    private AiBatchSuggestionRow map(ResultSet rs, int rowNum) throws SQLException {
        String dismissal = rs.getString("dismissal_reason");
        return new AiBatchSuggestionRow(
                rs.getObject("id", UUID.class),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("phase_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                SuggestionTriggerType.valueOf(rs.getString("trigger_type")),
                rs.getString("model_id"),
                rs.getString("prompt_version"),
                rs.getBoolean("diagnostic_only"),
                rs.getString("context_snapshot_jsonb"),
                rs.getString("summary_text"),
                (Double) rs.getObject("confidence_score"),
                rs.getString("evidence_cited_jsonb"),
                rs.getString("proposed_actions_jsonb"),
                SuggestionGuardrailStatus.valueOf(rs.getString("guardrail_status")),
                SuggestionStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("expires_at").toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getObject("command_id", UUID.class),
                rs.getString("reviewed_by"),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant(),
                BatchSuggestionJsonMapper.parseDismissalReason(dismissal),
                rs.getString("review_note"));
    }
}
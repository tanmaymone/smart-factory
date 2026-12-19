package com.factory.central.command;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CommandAuditJdbcRepository {

    private static final String INSERT_SQL =
            """
            INSERT INTO command_audit_logs (
                command_id, site_id, line_id, tag_code, requested_value, previous_value,
                requested_by, reason, status, rejection_reason, applied_value, created_at, acked_at,
                origin_type, batch_run_id, recipe_rule_id, proposal_id, ai_suggestion_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public CommandAuditJdbcRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate named) {
        this.jdbc = jdbc;
        this.named = named;
    }

    public CommandAuditLog insert(CommandAuditLog log) {
        jdbc.update(INSERT_SQL, ps -> bindInsert(ps, log));
        return log;
    }

    public CommandAuditLog insertFlushing(CommandAuditLog log) {
        return insert(log);
    }

    public CommandAuditLog save(CommandAuditLog log) {
        return insert(log);
    }

    public long count() {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class);
        return total == null ? 0L : total;
    }

    public List<CommandAuditLog> findAll() {
        return named.query("SELECT * FROM command_audit_logs ORDER BY created_at ASC", this::mapRow);
    }

    public int transitionFromDispatched(
            UUID commandId,
            String status,
            String appliedValue,
            String rejectionReason,
            Instant ackedAt) {
        return jdbc.update(
                """
                UPDATE command_audit_logs
                   SET status = ?,
                       applied_value = ?,
                       rejection_reason = ?,
                       acked_at = ?
                 WHERE command_id = ?
                   AND status = 'VALIDATED_DISPATCHED'
                """,
                status,
                appliedValue,
                rejectionReason,
                ackedAt == null ? null : OffsetDateTime.ofInstant(ackedAt, ZoneOffset.UTC),
                commandId);
    }

    public Optional<CommandAuditLog> findByCommandId(UUID commandId) {
        List<CommandAuditLog> rows =
                named.query("SELECT * FROM command_audit_logs WHERE command_id = :id", Map.of("id", commandId), this::mapRow);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<CommandAuditLog> findByCommandIdIn(Collection<UUID> commandIds) {
        if (commandIds == null || commandIds.isEmpty()) {
            return List.of();
        }
        return named.query(
                "SELECT * FROM command_audit_logs WHERE command_id IN (:ids)",
                new MapSqlParameterSource("ids", commandIds),
                this::mapRow);
    }

    public List<UUID> findAckedRecipeRuleIdsAmong(
            Collection<UUID> recipeRuleIds, Collection<CommandOriginType> originTypes) {
        if (recipeRuleIds == null || recipeRuleIds.isEmpty()) {
            return List.of();
        }
        List<String> origins = originTypes.stream().map(CommandOriginType::name).toList();
        return named.query(
                """
                SELECT DISTINCT recipe_rule_id FROM command_audit_logs
                 WHERE recipe_rule_id IN (:recipeRuleIds)
                   AND status = 'ACKED'
                   AND origin_type IN (:originTypes)
                """,
                new MapSqlParameterSource()
                        .addValue("recipeRuleIds", recipeRuleIds)
                        .addValue("originTypes", origins),
                (rs, rowNum) -> (UUID) rs.getObject("recipe_rule_id"));
    }

    public List<CommandAuditLog> findFiltered(
            String siteId,
            String lineId,
            String tagCode,
            CommandStatus status,
            CommandOriginType originType,
            UUID batchRunId,
            String requestedByPattern,
            Instant createdFrom,
            Instant createdTo,
            int limit,
            int offset) {
        FilterQuery filter = buildFilteredWhere(
                siteId, lineId, tagCode, status, originType, batchRunId, requestedByPattern, createdFrom, createdTo);
        filter.params().addValue("limit", limit);
        filter.params().addValue("offset", offset);
        return named.query(
                "SELECT * FROM command_audit_logs " + filter.whereClause() + " ORDER BY created_at DESC LIMIT :limit OFFSET :offset",
                filter.params(),
                this::mapRow);
    }

    public long countFiltered(
            String siteId,
            String lineId,
            String tagCode,
            CommandStatus status,
            CommandOriginType originType,
            UUID batchRunId,
            String requestedByPattern,
            Instant createdFrom,
            Instant createdTo) {
        FilterQuery filter = buildFilteredWhere(
                siteId, lineId, tagCode, status, originType, batchRunId, requestedByPattern, createdFrom, createdTo);
        Long count = named.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs " + filter.whereClause(), filter.params(), Long.class);
        return count == null ? 0L : count;
    }

    public boolean hasInFlightCommand(String siteId, String lineId, String tagCode) {
        Boolean exists = named.queryForObject(
                """
                SELECT EXISTS (
                  SELECT 1 FROM command_audit_logs
                   WHERE site_id = :siteId AND line_id = :lineId AND tag_code = :tagCode
                     AND status = 'VALIDATED_DISPATCHED')
                """,
                new MapSqlParameterSource("siteId", siteId).addValue("lineId", lineId).addValue("tagCode", tagCode),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public long countRecipeAutoSince(UUID batchRunId, UUID recipeRuleId, Instant since) {
        Long count = named.queryForObject(
                """
                SELECT COUNT(*) FROM command_audit_logs
                 WHERE batch_run_id = :batchRunId AND recipe_rule_id = :recipeRuleId
                   AND origin_type = 'RECIPE_AUTO' AND created_at >= :since
                """,
                new MapSqlParameterSource()
                        .addValue("batchRunId", batchRunId)
                        .addValue("recipeRuleId", recipeRuleId)
                        .addValue("since", Timestamp.from(since)),
                Long.class);
        return count == null ? 0L : count;
    }

    public long countRecipeAutoInBatch(UUID batchRunId, UUID recipeRuleId) {
        Long count = named.queryForObject(
                """
                SELECT COUNT(*) FROM command_audit_logs
                 WHERE batch_run_id = :batchRunId AND recipe_rule_id = :recipeRuleId
                   AND origin_type = 'RECIPE_AUTO'
                """,
                new MapSqlParameterSource("batchRunId", batchRunId).addValue("recipeRuleId", recipeRuleId),
                Long.class);
        return count == null ? 0L : count;
    }

    public List<CommandAuditLog> findRecipeAutoTerminalSince(UUID batchRunId, Instant since, int limit) {
        return named.query(
                """
                SELECT * FROM command_audit_logs
                 WHERE batch_run_id = :batchRunId
                   AND origin_type = 'RECIPE_AUTO'
                   AND created_at >= :since
                   AND status IN ('ACKED','REJECTED_VALIDATION','REJECTED_INTERLOCK','FAILED_EDGE','TIMEOUT')
                 ORDER BY created_at DESC
                 LIMIT :limit
                """,
                new MapSqlParameterSource()
                        .addValue("batchRunId", batchRunId)
                        .addValue("since", Timestamp.from(since))
                        .addValue("limit", limit),
                this::mapRow);
    }

    public List<CommandAuditLog> findExpiredDispatched(Instant cutoff, int limit) {
        return named.query(
                """
                SELECT * FROM command_audit_logs
                 WHERE status = 'VALIDATED_DISPATCHED' AND created_at <= :cutoff
                 ORDER BY created_at ASC
                 LIMIT :limit
                """,
                new MapSqlParameterSource("cutoff", Timestamp.from(cutoff)).addValue("limit", limit),
                this::mapRow);
    }

    public List<CommandAuditLog> findForTimeline(
            String siteId, String lineId, Instant from, Instant to, int limit, int offset) {
        TimelineQuery timeline = buildTimelineWhere(siteId, lineId, from, to);
        timeline.params().addValue("limit", limit);
        timeline.params().addValue("offset", offset);
        return named.query(
                "SELECT * FROM command_audit_logs "
                        + timeline.whereClause()
                        + " ORDER BY created_at DESC, command_id DESC LIMIT :limit OFFSET :offset",
                timeline.params(),
                this::mapRow);
    }

    public long countForTimeline(String siteId, String lineId, Instant from, Instant to) {
        TimelineQuery timeline = buildTimelineWhere(siteId, lineId, from, to);
        Long count = named.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs " + timeline.whereClause(), timeline.params(), Long.class);
        return count == null ? 0L : count;
    }

    private static FilterQuery buildFilteredWhere(
            String siteId,
            String lineId,
            String tagCode,
            CommandStatus status,
            CommandOriginType originType,
            UUID batchRunId,
            String requestedByPattern,
            Instant createdFrom,
            Instant createdTo) {
        StringBuilder where = new StringBuilder(" WHERE created_at >= :createdFrom AND created_at <= :createdTo");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("createdFrom", Timestamp.from(createdFrom))
                .addValue("createdTo", Timestamp.from(createdTo));
        if (siteId != null) {
            where.append(" AND site_id = :siteId");
            params.addValue("siteId", siteId);
        }
        if (lineId != null) {
            where.append(" AND line_id = :lineId");
            params.addValue("lineId", lineId);
        }
        if (tagCode != null) {
            where.append(" AND tag_code = :tagCode");
            params.addValue("tagCode", tagCode);
        }
        if (status != null) {
            where.append(" AND status = :status");
            params.addValue("status", status.asString());
        }
        if (originType != null) {
            where.append(" AND origin_type = :originType");
            params.addValue("originType", originType.name());
        }
        if (batchRunId != null) {
            where.append(" AND batch_run_id = :batchRunId");
            params.addValue("batchRunId", batchRunId);
        }
        if (requestedByPattern != null) {
            where.append(" AND LOWER(requested_by) LIKE :requestedByPattern");
            params.addValue("requestedByPattern", requestedByPattern);
        }
        return new FilterQuery(where.toString(), params);
    }

    private static TimelineQuery buildTimelineWhere(
            String siteId, String lineId, Instant from, Instant to) {
        StringBuilder where =
                new StringBuilder(" WHERE site_id = :siteId AND created_at >= :from AND created_at <= :to");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("siteId", siteId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));
        if (lineId != null && !lineId.isBlank()) {
            where.append(" AND line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
        return new TimelineQuery(where.toString(), params);
    }

    private record FilterQuery(String whereClause, MapSqlParameterSource params) {}

    private record TimelineQuery(String whereClause, MapSqlParameterSource params) {}

    private void bindInsert(java.sql.PreparedStatement ps, CommandAuditLog log) throws SQLException {
        ps.setObject(1, log.getCommandId());
        ps.setString(2, log.getSiteId());
        ps.setString(3, log.getLineId());
        ps.setString(4, log.getTagCode());
        ps.setString(5, log.getRequestedValue());
        ps.setString(6, log.getPreviousValue());
        ps.setString(7, log.getRequestedBy());
        ps.setString(8, log.getReason());
        ps.setString(9, log.getStatus().asString());
        ps.setString(10, log.getRejectionReason());
        ps.setString(11, log.getAppliedValue());
        ps.setObject(12, OffsetDateTime.ofInstant(log.getCreatedAt(), ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
        if (log.getAckedAt() == null) {
            ps.setNull(13, Types.TIMESTAMP_WITH_TIMEZONE);
        } else {
            ps.setObject(13, OffsetDateTime.ofInstant(log.getAckedAt(), ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
        }
        ps.setString(14, log.getOriginType().name());
        ps.setObject(15, log.getBatchRunId());
        ps.setObject(16, log.getRecipeRuleId());
        ps.setObject(17, log.getProposalId());
        ps.setObject(18, log.getAiSuggestionId());
    }

    private CommandAuditLog mapRow(ResultSet rs, int rowNum) throws SQLException {
        CommandProvenance provenance =
                new CommandProvenance(
                        CommandOriginType.valueOf(rs.getString("origin_type")),
                        (UUID) rs.getObject("batch_run_id"),
                        (UUID) rs.getObject("recipe_rule_id"),
                        (UUID) rs.getObject("proposal_id"),
                        (UUID) rs.getObject("ai_suggestion_id"));
        CommandAuditLog log =
                new CommandAuditLog(
                        (UUID) rs.getObject("command_id"),
                        rs.getString("site_id"),
                        rs.getString("line_id"),
                        rs.getString("tag_code"),
                        rs.getString("requested_value"),
                        rs.getString("previous_value"),
                        rs.getString("requested_by"),
                        rs.getString("reason"),
                        CommandStatus.fromString(rs.getString("status")),
                        rs.getString("rejection_reason"),
                        rs.getTimestamp("created_at").toInstant(),
                        provenance);
        log.attachTerminalFields(rs.getString("applied_value"), timestampToInstant(rs, "acked_at"));
        return log;
    }

    private static Instant timestampToInstant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }
}
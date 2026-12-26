package com.factory.central.command;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CriticalWriteJdbcRepository {

    private static final RowMapper<CriticalWriteRow> ROW_MAPPER = CriticalWriteJdbcRepository::mapRow;

    private final JdbcTemplate jdbcTemplate;

    public CriticalWriteJdbcRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void insertPending(CriticalWriteRow row) {
        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO critical_write_request (
                        id, site_id, line_id, tag_id, tag_code, requested_value, previous_value,
                        reason, requested_by, requested_at, expires_at, status,
                        origin_type, batch_run_id, recipe_rule_id, proposal_id,
                        ai_suggestion_id, ai_suggestion_action_index)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?)
                    """,
                    row.id(),
                    row.siteId(),
                    row.lineId(),
                    row.tagId(),
                    row.tagCode(),
                    row.requestedValue(),
                    row.previousValue(),
                    row.reason(),
                    row.requestedBy(),
                    Timestamp.from(row.requestedAt()),
                    Timestamp.from(row.expiresAt()),
                    row.originType().name(),
                    row.batchRunId(),
                    row.recipeRuleId(),
                    row.proposalId(),
                    row.aiSuggestionId(),
                    row.aiSuggestionActionIndex());
        } catch (DataIntegrityViolationException ex) {
            throw new CommandException(
                    CommandErrorCode.APPROVAL_ALREADY_PENDING,
                    "A pending critical write already exists for this tag",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
    }

    Optional<CriticalWriteRow> findById(UUID id) {
        List<CriticalWriteRow> rows =
                jdbcTemplate.query("SELECT * FROM critical_write_request WHERE id = ?", ROW_MAPPER, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    List<CriticalWriteRow> expirePendingForTag(String siteId, String lineId, String tagCode, Instant now) {
        return jdbcTemplate.query(
                """
                UPDATE critical_write_request
                   SET status = 'EXPIRED'
                 WHERE site_id = ? AND line_id = ? AND tag_code = ?
                   AND status = 'PENDING' AND expires_at <= ?
                RETURNING *
                """,
                ROW_MAPPER,
                siteId,
                lineId,
                tagCode,
                Timestamp.from(now));
    }

    int expireById(UUID id, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE critical_write_request
                   SET status = 'EXPIRED'
                 WHERE id = ? AND status = 'PENDING' AND expires_at <= ?
                """,
                id,
                Timestamp.from(now));
    }

    List<CriticalWriteRow> sweepExpired(Instant now, int limit) {
        return jdbcTemplate.query(
                """
                UPDATE critical_write_request
                   SET status = 'EXPIRED'
                 WHERE id IN (
                     SELECT id FROM critical_write_request
                      WHERE status = 'PENDING' AND expires_at <= ?
                      ORDER BY expires_at ASC
                      LIMIT ?
                 )
                RETURNING *
                """,
                ROW_MAPPER,
                Timestamp.from(now),
                limit);
    }

    int casApproved(
            UUID id, String reviewerId, Instant reviewedAt, UUID commandId, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE critical_write_request
                   SET status = 'APPROVED',
                       reviewed_by = ?,
                       reviewed_at = ?,
                       command_id = ?
                 WHERE id = ? AND status = 'PENDING' AND expires_at > ?
                """,
                reviewerId,
                Timestamp.from(reviewedAt),
                commandId,
                id,
                Timestamp.from(now));
    }

    int casRejectedValidation(
            UUID id,
            String reviewerId,
            Instant reviewedAt,
            String reviewNote,
            UUID commandId,
            String rejectedStatus,
            Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE critical_write_request
                   SET status = ?,
                       reviewed_by = ?,
                       reviewed_at = ?,
                       review_note = ?,
                       command_id = ?
                 WHERE id = ? AND status = 'PENDING' AND expires_at > ?
                """,
                rejectedStatus,
                reviewerId,
                Timestamp.from(reviewedAt),
                reviewNote,
                commandId,
                id,
                Timestamp.from(now));
    }

    int casHumanRejected(UUID id, String reviewerId, Instant reviewedAt, String reason, Instant now) {
        return jdbcTemplate.update(
                """
                UPDATE critical_write_request
                   SET status = 'REJECTED',
                       reviewed_by = ?,
                       reviewed_at = ?,
                       review_note = ?
                 WHERE id = ? AND status = 'PENDING' AND expires_at > ?
                """,
                reviewerId,
                Timestamp.from(reviewedAt),
                reason,
                id,
                Timestamp.from(now));
    }

    long countFiltered(
            String siteId,
            String lineId,
            String tagCode,
            CriticalWriteStatus status,
            String requestedByPattern) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM critical_write_request WHERE 1=1");
        List<Object> args = new ArrayList<>();
        appendFilters(sql, args, siteId, lineId, tagCode, status, requestedByPattern);
        Long count = jdbcTemplate.queryForObject(sql.toString(), Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    List<CriticalWriteRow> findFiltered(
            String siteId,
            String lineId,
            String tagCode,
            CriticalWriteStatus status,
            String requestedByPattern,
            int limit,
            int offset) {
        StringBuilder sql = new StringBuilder("SELECT * FROM critical_write_request WHERE 1=1");
        List<Object> args = new ArrayList<>();
        appendFilters(sql, args, siteId, lineId, tagCode, status, requestedByPattern);
        sql.append(" ORDER BY requested_at DESC LIMIT ? OFFSET ?");
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query(sql.toString(), ROW_MAPPER, args.toArray());
    }

    private static void appendFilters(
            StringBuilder sql,
            List<Object> args,
            String siteId,
            String lineId,
            String tagCode,
            CriticalWriteStatus status,
            String requestedByPattern) {
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND site_id = ?");
            args.add(siteId);
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND line_id = ?");
            args.add(lineId);
        }
        if (tagCode != null && !tagCode.isBlank()) {
            sql.append(" AND tag_code = ?");
            args.add(tagCode);
        }
        if (status != null) {
            sql.append(" AND status = ?");
            args.add(status.asString());
        }
        if (requestedByPattern != null) {
            sql.append(" AND LOWER(requested_by) LIKE ?");
            args.add(requestedByPattern);
        }
    }

    private static CriticalWriteRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new CriticalWriteRow(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getObject("tag_id", UUID.class),
                rs.getString("tag_code"),
                rs.getString("requested_value"),
                rs.getString("previous_value"),
                rs.getString("reason"),
                rs.getString("requested_by"),
                rs.getTimestamp("requested_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(),
                CriticalWriteStatus.fromString(rs.getString("status")),
                rs.getString("reviewed_by"),
                optionalInstant(rs, "reviewed_at"),
                rs.getString("review_note"),
                rs.getObject("command_id", UUID.class),
                CommandOriginType.fromString(rs.getString("origin_type")),
                rs.getObject("batch_run_id", UUID.class),
                rs.getObject("recipe_rule_id", UUID.class),
                rs.getObject("proposal_id", UUID.class),
                rs.getObject("ai_suggestion_id", UUID.class),
                (Integer) rs.getObject("ai_suggestion_action_index"));
    }

    private static Instant optionalInstant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }
}
package com.factory.central.shiftreport.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ShiftReportJdbcRepository {

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ShiftReportJdbcRepository(NamedParameterJdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void insertSchedule(ScheduleRow row) {
        jdbc.update(
                """
                INSERT INTO shift_report_schedule
                  (id, site_id, line_id, name, local_start, local_end, weekday_mask, enabled,
                   owner_actor_id, created_at, updated_at)
                VALUES
                  (:id, :siteId, :lineId, :name, :localStart, :localEnd, :weekdayMask, :enabled,
                   :ownerActorId, :createdAt, :updatedAt)
                """,
                scheduleParams(row));
    }

    public Optional<ScheduleRow> findSchedule(UUID id) {
        try {
            return Optional.of(jdbc.queryForObject(
                    "SELECT * FROM shift_report_schedule WHERE id = :id",
                    Map.of("id", id),
                    (rs, rowNum) -> mapSchedule(rs)));
        } catch (EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }

    public List<ScheduleRow> listSchedules(String siteId, String lineId) {
        return jdbc.query(
                """
                SELECT * FROM shift_report_schedule
                 WHERE site_id = :siteId AND line_id = :lineId
                 ORDER BY name
                """,
                Map.of("siteId", siteId, "lineId", lineId),
                (rs, row) -> mapSchedule(rs));
    }

    public List<ScheduleRow> listEnabledSchedules() {
        return jdbc.query("SELECT * FROM shift_report_schedule WHERE enabled = true ORDER BY site_id, line_id", (rs, row) ->
                mapSchedule(rs));
    }

    public int updateSchedule(ScheduleRow row) {
        return jdbc.update(
                """
                UPDATE shift_report_schedule
                   SET name = :name, local_start = :localStart, local_end = :localEnd,
                       weekday_mask = :weekdayMask, enabled = :enabled, updated_at = :updatedAt
                 WHERE id = :id
                """,
                scheduleParams(row));
    }

    public void deleteSchedule(UUID id) {
        jdbc.update("DELETE FROM shift_report_schedule WHERE id = :id", Map.of("id", id));
    }

    public void insertRecipient(RecipientRow row) {
        jdbc.update(
                """
                INSERT INTO shift_report_recipient (id, schedule_id, email, enabled, created_at)
                VALUES (:id, :scheduleId, :email, :enabled, :createdAt)
                """,
                Map.of(
                        "id", row.id(),
                        "scheduleId", row.scheduleId(),
                        "email", row.email(),
                        "enabled", row.enabled(),
                        "createdAt", Timestamp.from(row.createdAt())));
    }

    public List<RecipientRow> listRecipients(UUID scheduleId) {
        return jdbc.query(
                "SELECT * FROM shift_report_recipient WHERE schedule_id = :scheduleId ORDER BY email",
                Map.of("scheduleId", scheduleId),
                (rs, row) -> new RecipientRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("schedule_id", UUID.class),
                        rs.getString("email"),
                        rs.getBoolean("enabled"),
                        rs.getTimestamp("created_at").toInstant()));
    }

    public int countEnabledRecipients(UUID scheduleId) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shift_report_recipient WHERE schedule_id = :id AND enabled = true",
                Map.of("id", scheduleId),
                Long.class);
        return c == null ? 0 : c.intValue();
    }

    public long scheduleCount(String siteId, String lineId) {
        String sql =
                lineId == null || lineId.isBlank()
                        ? "SELECT COUNT(*) FROM shift_report_schedule WHERE site_id = :siteId"
                        : "SELECT COUNT(*) FROM shift_report_schedule WHERE site_id = :siteId AND line_id = :lineId";
        MapSqlParameterSource p = new MapSqlParameterSource("siteId", siteId);
        if (lineId != null && !lineId.isBlank()) {
            p.addValue("lineId", lineId);
        }
        Long c = jdbc.queryForObject(sql, p, Long.class);
        return c == null ? 0L : c;
    }

    public void purgeSchedules(String siteId, String lineId) {
        if (lineId == null || lineId.isBlank()) {
            jdbc.update("DELETE FROM shift_report_schedule WHERE site_id = :siteId", Map.of("siteId", siteId));
        } else {
            jdbc.update(
                    "DELETE FROM shift_report_schedule WHERE site_id = :siteId AND line_id = :lineId",
                    Map.of("siteId", siteId, "lineId", lineId));
        }
    }

    public boolean tryInsertRun(RunRow row) {
        try {
            jdbc.update(
                    """
                    INSERT INTO shift_report_run
                      (id, schedule_id, site_id, line_id, shift_window_start, shift_window_end,
                       status, claim_epoch, ai_status, ai_error_code, snapshot_json, ai_json,
                       claim_expires_at, created_at, updated_at)
                    VALUES
                      (:id, :scheduleId, :siteId, :lineId, :windowStart, :windowEnd,
                       :status, :claimEpoch, :aiStatus, :aiErrorCode, NULL, NULL,
                       :claimExpiresAt, :createdAt, :updatedAt)
                    """,
                    runInsertParams(row));
            return true;
        } catch (DataIntegrityViolationException ex) {
            return false;
        }
    }

    public Optional<RunRow> findRunByWindow(UUID scheduleId, Instant start, Instant end) {
        try {
            return Optional.of(jdbc.queryForObject(
                    """
                    SELECT * FROM shift_report_run
                     WHERE schedule_id = :scheduleId
                       AND shift_window_start = :start AND shift_window_end = :end
                    """,
                    Map.of(
                            "scheduleId", scheduleId,
                            "start", Timestamp.from(start),
                            "end", Timestamp.from(end)),
                    (rs, row) -> mapRun(rs)));
        } catch (EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }

    public Optional<RunRow> findRun(UUID id) {
        try {
            return Optional.of(jdbc.queryForObject(
                    "SELECT * FROM shift_report_run WHERE id = :id", Map.of("id", id), (rs, row) -> mapRun(rs)));
        } catch (EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }

    public int freezeSnapshot(
            UUID runId, long epoch, JsonNode snapshot, String aiStatus, String aiErrorCode, JsonNode aiJson, Instant leaseUntil, Instant now) {
        return jdbc.update(
                """
                UPDATE shift_report_run
                   SET status = 'DISPATCHING', snapshot_json = CAST(:snapshot AS jsonb),
                       ai_status = :aiStatus, ai_error_code = :aiErrorCode, ai_json = CAST(:aiJson AS jsonb),
                       claim_expires_at = :lease, updated_at = :now
                 WHERE id = :id AND status = 'CLAIMED' AND claim_epoch = :epoch
                """,
                new MapSqlParameterSource()
                        .addValue("id", runId)
                        .addValue("epoch", epoch)
                        .addValue("snapshot", snapshot.toString())
                        .addValue("aiStatus", aiStatus)
                        .addValue("aiErrorCode", aiErrorCode)
                        .addValue("aiJson", aiJson == null ? "null" : aiJson.toString())
                        .addValue("lease", Timestamp.from(leaseUntil))
                        .addValue("now", Timestamp.from(now)));
    }

    public int renewDispatchLease(UUID runId, long epoch, String recipientEmail, Instant leaseUntil, Instant now) {
        return jdbc.update(
                """
                UPDATE shift_report_run
                   SET claim_expires_at = :lease, updated_at = :now
                 WHERE id = :id AND status = 'DISPATCHING' AND claim_epoch = :epoch
                   AND NOT EXISTS (
                     SELECT 1 FROM shift_report_delivery d
                      WHERE d.run_id = :id AND lower(d.recipient_email) = lower(:email) AND d.outcome = 'SENT')
                """,
                Map.of(
                        "id", runId,
                        "epoch", epoch,
                        "email", recipientEmail,
                        "lease", Timestamp.from(leaseUntil),
                        "now", Timestamp.from(now)));
    }

    public Optional<RunEpoch> reclaimDispatchingWithSnapshot(
            UUID runId, Instant leaseUntil, Instant now, boolean sweeper, int maxRetries) {
        String failedClause = sweeper ? "status = 'FAILED' AND claim_expires_at <= :nowCheck" : "status = 'FAILED'";
        String sweeperEpoch = sweeper ? " AND claim_epoch < :maxRetries" : "";
        List<RunEpoch> rows = jdbc.query(
                """
                UPDATE shift_report_run
                   SET status = 'DISPATCHING', claim_epoch = claim_epoch + 1,
                       claim_expires_at = :lease, updated_at = :now
                 WHERE id = :id AND snapshot_json IS NOT NULL
                   AND ("""
                        + failedClause
                        + """
                         OR (status = 'DISPATCHING' AND claim_expires_at <= :nowCheck))
                """
                        + sweeperEpoch
                        + " RETURNING claim_epoch",
                new MapSqlParameterSource()
                        .addValue("id", runId)
                        .addValue("lease", Timestamp.from(leaseUntil))
                        .addValue("now", Timestamp.from(now))
                        .addValue("nowCheck", Timestamp.from(now))
                        .addValue("maxRetries", maxRetries),
                (rs, row) -> new RunEpoch(rs.getLong("claim_epoch")));
        return rows.stream().findFirst();
    }

    public boolean hasFrozenSnapshot(UUID runId) {
        Boolean v = jdbc.queryForObject(
                "SELECT snapshot_json IS NOT NULL FROM shift_report_run WHERE id = :id",
                Map.of("id", runId),
                Boolean.class);
        return Boolean.TRUE.equals(v);
    }

    public Optional<JsonNode> readSnapshotJson(UUID runId) {
        try {
            String json = jdbc.queryForObject(
                    "SELECT snapshot_json::text FROM shift_report_run WHERE id = :id",
                    Map.of("id", runId),
                    String.class);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readTree(json));
        } catch (EmptyResultDataAccessException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            return Optional.empty();
        }
    }

    public Optional<JsonNode> readAiJson(UUID runId) {
        try {
            String json = jdbc.queryForObject(
                    "SELECT ai_json::text FROM shift_report_run WHERE id = :id",
                    Map.of("id", runId),
                    String.class);
            if (json == null || json.isBlank() || "null".equals(json)) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readTree(json));
        } catch (EmptyResultDataAccessException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            return Optional.empty();
        }
    }

    public List<RunRow> listRuns(String siteId, String lineId, int offset, int limit) {
        return jdbc.query(
                """
                SELECT * FROM shift_report_run
                 WHERE site_id = :siteId AND line_id = :lineId
                 ORDER BY shift_window_end DESC
                 LIMIT :limit OFFSET :offset
                """,
                Map.of("siteId", siteId, "lineId", lineId, "limit", limit, "offset", offset),
                (rs, row) -> mapRun(rs));
    }

    public long countRuns(String siteId, String lineId) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shift_report_run WHERE site_id = :siteId AND line_id = :lineId",
                Map.of("siteId", siteId, "lineId", lineId),
                Long.class);
        return c == null ? 0L : c;
    }

    public Optional<RecipientRow> findRecipient(UUID scheduleId, UUID recipientId) {
        try {
            return Optional.of(jdbc.queryForObject(
                    """
                    SELECT * FROM shift_report_recipient
                     WHERE id = :id AND schedule_id = :scheduleId
                    """,
                    Map.of("id", recipientId, "scheduleId", scheduleId),
                    (rs, row) -> new RecipientRow(
                            rs.getObject("id", UUID.class),
                            rs.getObject("schedule_id", UUID.class),
                            rs.getString("email"),
                            rs.getBoolean("enabled"),
                            rs.getTimestamp("created_at").toInstant())));
        } catch (EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }

    public int updateRecipient(UUID recipientId, String email, boolean enabled) {
        return jdbc.update(
                "UPDATE shift_report_recipient SET email = :email, enabled = :enabled WHERE id = :id",
                Map.of("id", recipientId, "email", email, "enabled", enabled));
    }

    public void deleteRecipient(UUID recipientId) {
        jdbc.update("DELETE FROM shift_report_recipient WHERE id = :id", Map.of("id", recipientId));
    }

    public int finalizeRun(UUID runId, long epoch, String status, Instant backoffUntil, Instant now) {
        return jdbc.update(
                """
                UPDATE shift_report_run
                   SET status = :status,
                       claim_expires_at = CASE WHEN :status = 'FAILED' THEN :backoff ELSE claim_expires_at END,
                       updated_at = :now
                 WHERE id = :id AND status = 'DISPATCHING' AND claim_epoch = :epoch
                """,
                Map.of(
                        "id", runId,
                        "epoch", epoch,
                        "status", status,
                        "backoff", Timestamp.from(backoffUntil),
                        "now", Timestamp.from(now)));
    }

    public Optional<RunEpoch> reclaimClaimedNullSnapshot(UUID runId, Instant leaseUntil, Instant now, boolean sweeper, int maxRetries) {
        String extra = sweeper ? " AND claim_epoch < :maxRetries" : "";
        List<RunEpoch> rows = jdbc.query(
                """
                UPDATE shift_report_run
                   SET status = 'CLAIMED', claim_epoch = claim_epoch + 1,
                       claim_expires_at = :lease, updated_at = :now
                 WHERE id = :id AND status = 'CLAIMED' AND snapshot_json IS NULL
                   AND claim_expires_at <= :nowCheck
                """
                        + extra
                        + " RETURNING claim_epoch",
                new MapSqlParameterSource()
                        .addValue("id", runId)
                        .addValue("lease", Timestamp.from(leaseUntil))
                        .addValue("now", Timestamp.from(now))
                        .addValue("nowCheck", Timestamp.from(now))
                        .addValue("maxRetries", maxRetries),
                (rs, row) -> new RunEpoch(rs.getLong("claim_epoch")));
        return rows.stream().findFirst();
    }

    public boolean hasSentDelivery(UUID runId, String email) {
        Long c = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM shift_report_delivery
                 WHERE run_id = :runId AND lower(recipient_email) = lower(:email) AND outcome = 'SENT'
                """,
                Map.of("runId", runId, "email", email),
                Long.class);
        return c != null && c > 0;
    }

    public void insertDelivery(UUID id, UUID runId, long attemptNo, String email, String outcome, String detail, Instant at) {
        jdbc.update(
                """
                INSERT INTO shift_report_delivery
                  (id, run_id, attempt_no, recipient_email, outcome, detail, payload_sha256, attempted_at)
                VALUES (:id, :runId, :attemptNo, :email, :outcome, :detail, NULL, :at)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("runId", runId)
                        .addValue("attemptNo", attemptNo)
                        .addValue("email", email)
                        .addValue("outcome", outcome)
                        .addValue("detail", detail)
                        .addValue("at", Timestamp.from(at)));
    }

    public List<DeliveryRow> listDeliveries(UUID runId) {
        return jdbc.query(
                """
                SELECT * FROM shift_report_delivery WHERE run_id = :runId ORDER BY attempted_at ASC
                """,
                Map.of("runId", runId),
                (rs, row) -> new DeliveryRow(
                        rs.getObject("id", UUID.class),
                        rs.getLong("attempt_no"),
                        rs.getString("recipient_email"),
                        rs.getString("outcome"),
                        rs.getString("detail"),
                        rs.getTimestamp("attempted_at").toInstant()));
    }

    public long countSentDeliveries(UUID runId) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shift_report_delivery WHERE run_id = :runId AND outcome = 'SENT'",
                Map.of("runId", runId),
                Long.class);
        return c == null ? 0L : c;
    }

    public Optional<RunEpochStatus> readRunEpochStatus(UUID runId) {
        try {
            return Optional.of(jdbc.queryForObject(
                    "SELECT status, claim_epoch FROM shift_report_run WHERE id = :id",
                    Map.of("id", runId),
                    (rs, row) -> new RunEpochStatus(rs.getString("status"), rs.getLong("claim_epoch"))));
        } catch (EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }

    private MapSqlParameterSource scheduleParams(ScheduleRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("siteId", row.siteId())
                .addValue("lineId", row.lineId())
                .addValue("name", row.name())
                .addValue("localStart", row.localStart())
                .addValue("localEnd", row.localEnd())
                .addValue("weekdayMask", row.weekdayMask())
                .addValue("enabled", row.enabled())
                .addValue("ownerActorId", row.ownerActorId())
                .addValue("createdAt", Timestamp.from(row.createdAt()))
                .addValue("updatedAt", Timestamp.from(row.updatedAt()));
    }

    private MapSqlParameterSource runInsertParams(RunRow row) {
        return new MapSqlParameterSource()
                .addValue("id", row.id())
                .addValue("scheduleId", row.scheduleId())
                .addValue("siteId", row.siteId())
                .addValue("lineId", row.lineId())
                .addValue("windowStart", Timestamp.from(row.shiftWindowStart()))
                .addValue("windowEnd", Timestamp.from(row.shiftWindowEnd()))
                .addValue("status", row.status())
                .addValue("claimEpoch", row.claimEpoch())
                .addValue("aiStatus", row.aiStatus())
                .addValue("aiErrorCode", row.aiErrorCode())
                .addValue("claimExpiresAt", Timestamp.from(row.claimExpiresAt()))
                .addValue("createdAt", Timestamp.from(row.createdAt()))
                .addValue("updatedAt", Timestamp.from(row.updatedAt()));
    }

    private static ScheduleRow mapSchedule(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ScheduleRow(
                rs.getObject("id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getString("name"),
                rs.getTime("local_start").toLocalTime(),
                rs.getTime("local_end").toLocalTime(),
                rs.getInt("weekday_mask"),
                rs.getBoolean("enabled"),
                rs.getString("owner_actor_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private RunRow mapRun(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RunRow(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                rs.getString("site_id"),
                rs.getString("line_id"),
                rs.getTimestamp("shift_window_start").toInstant(),
                rs.getTimestamp("shift_window_end").toInstant(),
                rs.getString("status"),
                rs.getLong("claim_epoch"),
                rs.getString("ai_status"),
                rs.getString("ai_error_code"),
                rs.getTimestamp("claim_expires_at").toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    public record ScheduleRow(
            UUID id,
            String siteId,
            String lineId,
            String name,
            LocalTime localStart,
            LocalTime localEnd,
            int weekdayMask,
            boolean enabled,
            String ownerActorId,
            Instant createdAt,
            Instant updatedAt) {}

    public record RecipientRow(
            UUID id, UUID scheduleId, String email, boolean enabled, Instant createdAt) {}

    public record RunRow(
            UUID id,
            UUID scheduleId,
            String siteId,
            String lineId,
            Instant shiftWindowStart,
            Instant shiftWindowEnd,
            String status,
            long claimEpoch,
            String aiStatus,
            String aiErrorCode,
            Instant claimExpiresAt,
            Instant createdAt,
            Instant updatedAt) {}

    public record DeliveryRow(
            UUID id, long attemptNo, String email, String outcome, String detail, Instant attemptedAt) {}

    public record RunEpoch(long claimEpoch) {}

    public record RunEpochStatus(String status, long claimEpoch) {}
}
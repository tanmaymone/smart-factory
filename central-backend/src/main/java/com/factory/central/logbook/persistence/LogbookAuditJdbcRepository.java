package com.factory.central.logbook.persistence;

import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditEventItem;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookAuditJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookAuditJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int insert(
            UUID id,
            String kind,
            String action,
            String siteId,
            String lineId,
            String entityId,
            String actorId,
            String summary,
            String detailsJson,
            Instant occurredAt) {
        String sql =
                """
                INSERT INTO logbook_audit_events (
                    id, kind, action, site_id, line_id, entity_id, actor_id, summary, details_json, occurred_at
                ) VALUES (
                    :id, :kind, :action, :siteId, :lineId, :entityId, :actorId, :summary, :detailsJson, :occurredAt
                )
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("kind", kind)
                .addValue("action", action)
                .addValue("siteId", siteId)
                .addValue("lineId", lineId)
                .addValue("entityId", entityId)
                .addValue("actorId", actorId)
                .addValue("summary", summary)
                .addValue("detailsJson", detailsJson)
                .addValue("occurredAt", Timestamp.from(occurredAt));
        return jdbcTemplate.update(sql, params);
    }

    public long countPage(
            String kind, String siteId, String lineId, String actorId, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM logbook_audit_events e WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendAuditFilters(sql, params, kind, siteId, lineId, actorId, from, to);
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count == null ? 0 : count;
    }

    public List<LogbookAuditEventItem> findPage(
            String kind,
            String siteId,
            String lineId,
            String actorId,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT id, kind, action, site_id, line_id, entity_id, actor_id, summary, details_json, occurred_at
                  FROM logbook_audit_events e
                 WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendAuditFilters(sql, params, kind, siteId, lineId, actorId, from, to);
        sql.append(" ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        return jdbcTemplate.query(
                sql.toString(),
                params,
                (rs, rowNum) ->
                        new LogbookAuditEventItem(
                                rs.getObject("id", UUID.class),
                                rs.getString("kind"),
                                rs.getString("action"),
                                rs.getString("site_id"),
                                rs.getString("line_id"),
                                rs.getString("entity_id"),
                                rs.getString("actor_id"),
                                rs.getString("summary"),
                                rs.getString("details_json"),
                                rs.getTimestamp("occurred_at").toInstant(),
                                null,
                                null));
    }

    private static void appendAuditFilters(
            StringBuilder sql,
            MapSqlParameterSource params,
            String kind,
            String siteId,
            String lineId,
            String actorId,
            Instant from,
            Instant to) {
        if (kind != null && !kind.isBlank()) {
            sql.append(" AND e.kind = :kind");
            params.addValue("kind", kind.trim());
        }
        if (siteId != null && !siteId.isBlank()) {
            sql.append(" AND e.site_id = :siteId");
            params.addValue("siteId", siteId.trim());
        }
        if (lineId != null && !lineId.isBlank()) {
            sql.append(" AND e.line_id = :lineId");
            params.addValue("lineId", lineId.trim());
        }
        if (actorId != null && !actorId.isBlank()) {
            sql.append(" AND e.actor_id = :actorId");
            params.addValue("actorId", actorId.trim());
        }
        if (from != null) {
            sql.append(" AND e.occurred_at >= :from");
            params.addValue("from", Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND e.occurred_at <= :to");
            params.addValue("to", Timestamp.from(to));
        }
    }
}
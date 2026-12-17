package com.factory.central.logbook.persistence;

import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LogbookEvidenceReviewJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public LogbookEvidenceReviewJdbcRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insertReview(UUID readingId, String verdict, String issues, String modelId, Instant reviewedAt) {
        String sql =
                """
                INSERT INTO logbook_evidence_review (reading_id, verdict, issues, model_id, reviewed_at)
                VALUES (:readingId, :verdict, :issues, :modelId, :reviewedAt)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("readingId", readingId)
                .addValue("verdict", verdict)
                .addValue("issues", issues)
                .addValue("modelId", modelId)
                .addValue("reviewedAt", reviewedAt == null ? null : Timestamp.from(reviewedAt));
        jdbcTemplate.update(sql, params);
    }

    public int updatePending(
            UUID readingId, String verdict, String issues, String modelId, Instant reviewedAt) {
        String sql =
                """
                UPDATE logbook_evidence_review
                   SET verdict = :verdict, issues = :issues, model_id = :modelId, reviewed_at = :reviewedAt
                 WHERE reading_id = :readingId AND verdict = 'PENDING'
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("readingId", readingId)
                .addValue("verdict", verdict)
                .addValue("issues", issues)
                .addValue("modelId", modelId)
                .addValue("reviewedAt", Timestamp.from(reviewedAt));
        return jdbcTemplate.update(sql, params);
    }

    public Map<UUID, EvidenceReviewView> findByReadingIds(Collection<UUID> readingIds) {
        if (readingIds == null || readingIds.isEmpty()) {
            return Map.of();
        }
        String sql =
                """
                SELECT reading_id, verdict, issues
                  FROM logbook_evidence_review
                 WHERE reading_id IN (:ids)
                """;
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(sql, Map.of("ids", readingIds));
        Map<UUID, EvidenceReviewView> out = new HashMap<>();
        for (Map<String, Object> row : rows) {
            UUID id = (UUID) row.get("reading_id");
            out.put(id, new EvidenceReviewView((String) row.get("verdict"), (String) row.get("issues")));
        }
        return out;
    }

    public EvidenceReviewView findOne(UUID readingId) {
        String sql =
                """
                SELECT verdict, issues FROM logbook_evidence_review WHERE reading_id = :id
                """;
        List<EvidenceReviewView> rows = jdbcTemplate.query(
                sql,
                Map.of("id", readingId),
                (rs, rowNum) -> mapReview(rs));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static EvidenceReviewView mapReview(ResultSet rs) throws SQLException {
        return new EvidenceReviewView(rs.getString("verdict"), rs.getString("issues"));
    }
}
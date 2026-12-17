package com.factory.central.ingestion;

import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.ingestion.read.ShiftTelemetryReadPort;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.cache.StalenessProperties;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ShiftTelemetryReadService implements ShiftTelemetryReadPort {

    private static final int QUERY_TIMEOUT_MS = 15_000;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate readOnlyTx;
    private final LatestTagCache latestTagCache;
    private final RegistryLivenessService livenessService;
    private final StalenessProperties stalenessProperties;
    private final java.time.Clock clock;

    public ShiftTelemetryReadService(
            NamedParameterJdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            LatestTagCache latestTagCache,
            RegistryLivenessService livenessService,
            StalenessProperties stalenessProperties,
            java.time.Clock clock) {
        this.jdbc = jdbc;
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
        this.latestTagCache = latestTagCache;
        this.livenessService = livenessService;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
    }

    @Override
    public WindowTagSummary summarizeWindow(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxTags) {
        int cap = Math.max(1, maxTags);
        return readOnlyTx.execute(status -> {
            jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + QUERY_TIMEOUT_MS + "ms', true)");
            String sql =
                    """
                    SELECT tag_code,
                           COUNT(*)::bigint AS sample_count,
                           MIN(numeric_value) AS min_v,
                           MAX(numeric_value) AS max_v,
                           AVG(numeric_value) AS avg_v,
                           SUM(CASE WHEN upper(btrim(quality)) IN ('BAD','UNCERTAIN') THEN 1 ELSE 0 END)::bigint AS bad_cnt
                      FROM telemetry_history
                     WHERE site_id = :siteId AND line_id = :lineId
                       AND time >= :from AND time < :to
                     GROUP BY tag_code
                     ORDER BY tag_code
                     LIMIT :limitPlus
                    """;
            MapSqlParameterSource params = new MapSqlParameterSource()
                    .addValue("siteId", siteId)
                    .addValue("lineId", lineId)
                    .addValue("from", Timestamp.from(from))
                    .addValue("to", Timestamp.from(toExclusive))
                    .addValue("limitPlus", cap + 1);
            List<TagWindowStats> rows = jdbc.query(
                    sql,
                    params,
                    (rs, row) -> new TagWindowStats(
                            rs.getString("tag_code"),
                            rs.getLong("sample_count"),
                            rs.getObject("min_v", Double.class),
                            rs.getObject("max_v", Double.class),
                            rs.getObject("avg_v", Double.class),
                            rs.getLong("bad_cnt")));
            boolean truncated = rows.size() > cap;
            if (truncated) {
                rows = List.copyOf(rows.subList(0, cap));
            }
            long badTotal = rows.stream().mapToLong(TagWindowStats::badQualityCount).sum();
            return new WindowTagSummary(rows, badTotal, truncated);
        });
    }

    @Override
    public List<NearestGoodSample> findNearestGoodNumericSamples(
            String siteId, String lineId, List<TagTimestampKey> lookups, Duration maxPriorLookback) {
        if (lookups == null || lookups.isEmpty()) {
            return List.of();
        }
        return readOnlyTx.execute(status -> {
            jdbc.getJdbcTemplate().execute("SELECT set_config('statement_timeout', '" + QUERY_TIMEOUT_MS + "ms', true)");
            List<NearestGoodSample> out = new ArrayList<>();
            for (TagTimestampKey key : lookups) {
                if (key.tagCode() == null || key.tagCode().isBlank() || key.recordedAt() == null) {
                    continue;
                }
                Instant from = key.recordedAt().minus(maxPriorLookback);
                String sql =
                        """
                        SELECT time, numeric_value
                          FROM telemetry_history
                         WHERE site_id = :siteId AND line_id = :lineId AND tag_code = :tagCode
                           AND time >= :from AND time <= :to
                           AND upper(btrim(quality)) = 'GOOD'
                           AND numeric_value IS NOT NULL
                         ORDER BY time DESC
                         LIMIT 1
                        """;
                MapSqlParameterSource params = new MapSqlParameterSource()
                        .addValue("siteId", siteId)
                        .addValue("lineId", lineId)
                        .addValue("tagCode", key.tagCode())
                        .addValue("from", Timestamp.from(from))
                        .addValue("to", Timestamp.from(key.recordedAt()));
                jdbc.query(sql, params, rs -> {
                    if (rs.next()) {
                        out.add(new NearestGoodSample(
                                key.tagCode(),
                                key.recordedAt(),
                                rs.getDouble("numeric_value"),
                                rs.getTimestamp("time").toInstant()));
                    }
                });
            }
            return List.copyOf(out);
        });
    }

    @Override
    public List<ShiftTelemetryAlarmRow> readLiveAlarmSnapshot(String siteId, String lineId) {
        Instant now = clock.instant();
        long tagStaleMs = stalenessProperties.getTagStaleMs();
        List<LatestTagState> alarms = livenessService.filterLive(latestTagCache.findAlarms(siteId, lineId));
        List<ShiftTelemetryAlarmRow> out = new ArrayList<>();
        for (LatestTagState state : alarms) {
            if (state.timestamp() != null) {
                long ageMs = Duration.between(state.timestamp(), now).toMillis();
                if (ageMs > tagStaleMs) {
                    continue;
                }
            }
            Double numeric = coerceNumeric(state.value());
            out.add(new ShiftTelemetryAlarmRow(
                    state.tagCode(),
                    numeric,
                    state.alarmFrozen(),
                    state.timestamp(),
                    now));
        }
        return List.copyOf(out);
    }

    private static Double coerceNumeric(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        return null;
    }
}
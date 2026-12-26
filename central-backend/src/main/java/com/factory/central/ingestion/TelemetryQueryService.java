package com.factory.central.ingestion;

import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.trend.TrendInterval;
import com.factory.central.trend.TrendIntervalException;
import com.factory.central.trend.TrendIntervalParser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class TelemetryQueryService {

    private static final int DEFAULT_LIMIT = 500;
    private static final int MAX_LIMIT = 1000;

    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final RegistryLivenessService livenessService;
    private final TelemetryHistoryRepository historyRepository;
    private final LatestTagCacheHydrationService cacheHydrationService;
    private final Clock clock;

    public TelemetryQueryService(
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            RegistryLivenessService livenessService,
            TelemetryHistoryRepository historyRepository,
            LatestTagCacheHydrationService cacheHydrationService,
            Clock clock) {
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.livenessService = livenessService;
        this.historyRepository = historyRepository;
        this.cacheHydrationService = cacheHydrationService;
        this.clock = clock;
    }

    public List<LatestTagStateResponse> latestResponses(String siteId, String lineId, String tagCode) {
        Instant now = clock.instant();
        cacheHydrationService.hydrateMissing(siteId, lineId, tagCode);
        long tagStaleMs = stalenessProperties.getTagStaleMs();
        return livenessService
                .filterLive(latestTagCache.find(siteId, lineId, tagCode))
                .stream()
                .map(state -> LatestTagStateResponse.from(state, freshnessFor(state, now)))
                .map(response -> suppressAlarmsWhenAged(response, tagStaleMs))
                .toList();
    }

    public List<LatestTagStateResponse> alarmResponses(String siteId, String lineId) {
        Instant now = clock.instant();
        long tagStaleMs = stalenessProperties.getTagStaleMs();
        return livenessService.filterLive(latestTagCache.findAlarms(siteId, lineId)).stream()
                .map(state -> LatestTagStateResponse.from(state, freshnessFor(state, now)))
                .filter(response -> isAlarmSampleFresh(response, tagStaleMs))
                .toList();
    }

    public List<EdgeHealthResponse> edgeStatus(String siteId) {
        Instant now = clock.instant();
        if (siteId != null && !siteId.isBlank()) {
            return edgeHealthCache
                    .get(siteId.trim())
                    .map(state -> List.of(EdgeHealthResponse.from(siteView(state, now))))
                    .orElseGet(() -> List.of(EdgeHealthResponse.from(EdgeHealthEvaluator.unknownView(siteId, now))));
        }
        return edgeHealthCache.findAll().stream()
                .map(state -> EdgeHealthResponse.from(siteView(state, now)))
                .toList();
    }

    private EdgeHealthView siteView(EdgeHealthState state, Instant now) {
        return EdgeHealthEvaluator.evaluateSite(state, now, stalenessProperties);
    }

    private static boolean isAlarmSampleFresh(LatestTagStateResponse response, long tagStaleMs) {
        if (response.stale()) {
            return false;
        }
        Long ageMs = response.ageMs();
        return ageMs == null || ageMs <= tagStaleMs;
    }

    private static LatestTagStateResponse suppressAlarmsWhenAged(
            LatestTagStateResponse response, long tagStaleMs) {
        if (response.severity() == AlarmSeverity.NONE) {
            return response;
        }
        Long ageMs = response.ageMs();
        if (ageMs == null || ageMs <= tagStaleMs) {
            return response;
        }
        return new LatestTagStateResponse(
                response.siteId(),
                response.lineId(),
                response.tagCode(),
                response.value(),
                response.quality(),
                response.timestamp(),
                AlarmSeverity.NONE,
                null,
                false,
                null,
                null,
                response.observedDataType(),
                response.nodeWritable(),
                response.ageMs(),
                response.stale(),
                response.staleReason());
    }

    private TagFreshness freshnessFor(LatestTagState state, Instant now) {
        EdgeHealthView site =
                edgeHealthCache
                        .get(state.siteId())
                        .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                        .orElse(EdgeHealthEvaluator.unknownView(state.siteId(), now));
        return EdgeHealthEvaluator.evaluateTag(state, site, now, stalenessProperties);
    }

    public List<TelemetryHistoryRow> history(
            String siteId, String lineId, String tagCode, String fromRaw, String toRaw, Integer limitRaw) {
        HistoryWindow window = resolveHistoryWindow(siteId, lineId, tagCode, fromRaw, toRaw);
        int limit = limitRaw == null ? DEFAULT_LIMIT : limitRaw;
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    "limit must be between 1 and " + MAX_LIMIT,
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail(
                            "limit", "must be between 1 and " + MAX_LIMIT)));
        }

        return historyRepository.findHistory(siteId, lineId, tagCode, window.from(), window.to(), limit);
    }

    public TelemetryHistoryStatsResponse historyStats(
            String siteId, String lineId, String tagCode, String fromRaw, String toRaw, String intervalRaw) {
        HistoryWindow window = resolveHistoryWindow(siteId, lineId, tagCode, fromRaw, toRaw);
        TrendInterval interval = parseTrendInterval(intervalRaw);
        try {
            interval.assertBucketCap(window.from(), window.to());
        } catch (TrendIntervalException ex) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    ex.getMessage(),
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail(ex.field(), ex.getMessage())));
        }
        TelemetrySeriesSummary summary =
                historyRepository.findTelemetrySummary(siteId, lineId, tagCode, window.from(), window.to());
        List<TelemetrySeriesBucket> buckets = historyRepository.findTelemetryBuckets(
                siteId, lineId, tagCode, window.from(), window.to(), interval);
        return TelemetryHistoryStatsResponse.of(
                window.from(), window.to(), interval.token(), summary, buckets);
    }

    private HistoryWindow resolveHistoryWindow(
            String siteId, String lineId, String tagCode, String fromRaw, String toRaw) {
        if (siteId == null
                || siteId.isBlank()
                || lineId == null
                || lineId.isBlank()
                || tagCode == null
                || tagCode.isBlank()) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    "siteId, lineId, and tagCode are required",
                    HttpStatus.BAD_REQUEST);
        }

        Optional<Instant> parsedFrom = parseQueryInstant(fromRaw, "from");
        Optional<Instant> parsedTo = parseQueryInstant(toRaw, "to");

        Instant to;
        Instant from;
        if (parsedFrom.isEmpty() && parsedTo.isEmpty()) {
            to = clock.instant();
            from = to.minus(Duration.ofHours(1));
        } else if (parsedFrom.isPresent() && parsedTo.isEmpty()) {
            from = parsedFrom.get();
            to = clock.instant();
        } else if (parsedFrom.isEmpty()) {
            to = parsedTo.get();
            from = to.minus(Duration.ofHours(1));
        } else {
            from = parsedFrom.get();
            to = parsedTo.get();
        }

        if (!from.isBefore(to)) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    "from must be before to",
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail("from", "must be before to")));
        }
        return new HistoryWindow(from, to);
    }

    private static TrendInterval parseTrendInterval(String intervalRaw) {
        try {
            return TrendIntervalParser.parseRequired(intervalRaw);
        } catch (TrendIntervalException ex) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    ex.getMessage(),
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail(ex.field(), ex.getMessage())));
        }
    }

    private record HistoryWindow(Instant from, Instant to) {}

    private Optional<Instant> parseQueryInstant(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        if (TimestampParser.isZoneLessLocalDateTime(raw)) {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    field + " must include Z or a numeric offset",
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail(
                            field, "must include Z or a numeric offset")));
        }
        return TimestampParser.parseInstant(raw).or(() -> {
            throw new IngestionException(
                    IngestionErrorCode.INVALID_PARAMETER,
                    field + " must be an ISO-8601 timestamp with offset or Z",
                    HttpStatus.BAD_REQUEST,
                    List.of(new IngestReadingError.FieldErrorDetail(
                            field, "must be ISO-8601 with offset or Z")));
        });
    }
}

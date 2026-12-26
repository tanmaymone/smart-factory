package com.factory.central.ingestion;

import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Fills in-memory latest cache from TimescaleDB when points are missing (e.g. after central restart
 * while steady tags produce no new MQTT COV).
 */
@Service
public class LatestTagCacheHydrationService {

    private final LatestTagCache latestTagCache;
    private final TelemetryHistoryRepository historyRepository;
    private final TagMappingRepository tagMappingRepository;
    private final RegistryLivenessService livenessService;
    private final Clock clock;

    public LatestTagCacheHydrationService(
            LatestTagCache latestTagCache,
            TelemetryHistoryRepository historyRepository,
            TagMappingRepository tagMappingRepository,
            RegistryLivenessService livenessService,
            Clock clock) {
        this.latestTagCache = latestTagCache;
        this.historyRepository = historyRepository;
        this.tagMappingRepository = tagMappingRepository;
        this.livenessService = livenessService;
        this.clock = clock;
    }

    /**
     * @return number of cache entries added from history for this scope
     */
    public int hydrateMissing(String siteId, String lineId, String tagCode) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank()) {
            return 0;
        }
        String site = siteId.trim();
        String line = lineId.trim();
        Set<String> liveTagCodes = new HashSet<>();
        for (TagMapping tag : tagMappingRepository.findBySiteIdAndLineId(site, line)) {
            if (!livenessService.isLive(tag)) {
                continue;
            }
            if (tagCode != null && !tagCode.isBlank() && !tagCode.trim().equals(tag.getTagCode())) {
                continue;
            }
            if (latestTagCache.get(site, line, tag.getTagCode()).isPresent()) {
                continue;
            }
            liveTagCodes.add(tag.getTagCode());
        }
        if (liveTagCodes.isEmpty()) {
            return 0;
        }
        List<TelemetryHistoryRow> latestRows = historyRepository.findLatestPerTag(site, line);
        int hydrated = 0;
        for (TelemetryHistoryRow row : latestRows) {
            if (!liveTagCodes.contains(row.tagCode())) {
                continue;
            }
            TagMapping tag = tagMappingRepository
                    .findBySiteIdAndLineIdAndTagCode(site, line, row.tagCode())
                    .orElse(null);
            if (tag == null || !livenessService.isLive(tag)) {
                continue;
            }
            if (latestTagCache.get(site, line, row.tagCode()).isPresent()) {
                continue;
            }
            Object value = resolveValue(row);
            if (value == null) {
                continue;
            }
            String quality =
                    row.quality() == null || row.quality().isBlank() ? "GOOD" : row.quality().trim();
            // Display-only backfill: do not raise threshold alarms from aged DB rows.
            LatestTagState state = LatestTagState.initial(
                    site,
                    line,
                    row.tagCode(),
                    value,
                    quality,
                    row.time(),
                    AlarmSeverity.NONE,
                    null,
                    null,
                    null);
            latestTagCache.put(state);
            hydrated++;
        }
        return hydrated;
    }

    /** After edge or central recovery, warm cache for every live line at the site. */
    public int hydrateMissingForSite(String siteId) {
        if (siteId == null || siteId.isBlank()) {
            return 0;
        }
        String site = siteId.trim();
        Set<String> lines = new LinkedHashSet<>();
        for (TagMapping tag : tagMappingRepository.findBySiteId(site)) {
            if (livenessService.isLive(tag)) {
                lines.add(tag.getLineId());
            }
        }
        int hydrated = 0;
        for (String line : lines) {
            hydrated += hydrateMissing(site, line, null);
        }
        return hydrated;
    }

    private static Object resolveValue(TelemetryHistoryRow row) {
        if (row.numericValue() != null) {
            return row.numericValue();
        }
        if (row.booleanValue() != null) {
            return row.booleanValue();
        }
        return row.stringValue();
    }
}
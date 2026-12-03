package com.factory.central.ingestion;

import com.factory.central.ingestion.LatestTelemetryReader.LiveTagSnapshot;
import com.factory.central.ingestion.LatestTelemetryReader.TagScopeKey;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class LatestTelemetryReaderService implements LatestTelemetryReader {

    private final TelemetryQueryService telemetryQueryService;

    public LatestTelemetryReaderService(TelemetryQueryService telemetryQueryService) {
        this.telemetryQueryService = telemetryQueryService;
    }

    @Override
    public Map<TagScopeKey, LiveTagSnapshot> findLatestForScope(String siteId, String lineId) {
        Map<TagScopeKey, LiveTagSnapshot> out = new LinkedHashMap<>();
        for (LatestTagStateResponse response : telemetryQueryService.latestResponses(siteId, lineId, null)) {
            TagScopeKey key =
                    new TagScopeKey(response.siteId(), response.lineId(), response.tagCode());
            out.put(key, toSnapshot(response));
        }
        return Map.copyOf(out);
    }

    static LiveTagSnapshot toSnapshot(LatestTagStateResponse response) {
        Double numeric = null;
        Object value = response.value();
        if (value instanceof Number n) {
            double d = n.doubleValue();
            if (Double.isFinite(d)) {
                numeric = d;
            }
        }
        return new LiveTagSnapshot(
                response.siteId(),
                response.lineId(),
                response.tagCode(),
                value,
                numeric,
                response.quality(),
                response.timestamp(),
                response.ageMs(),
                response.stale(),
                response.staleReason());
    }
}
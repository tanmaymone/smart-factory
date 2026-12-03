package com.factory.central.logbook.service;

import com.factory.central.ingestion.LatestTelemetryReader;
import com.factory.central.ingestion.LatestTelemetryReader.LiveTagSnapshot;
import com.factory.central.ingestion.LatestTelemetryReader.TagScopeKey;
import com.factory.central.logbook.web.dto.LinkedTelemetryView;
import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class LogbookLinkedTelemetryService {

    private final ActiveTagLookup activeTagLookup;
    private final LatestTelemetryReader latestTelemetryReader;

    public LogbookLinkedTelemetryService(ActiveTagLookup activeTagLookup, LatestTelemetryReader latestTelemetryReader) {
        this.activeTagLookup = activeTagLookup;
        this.latestTelemetryReader = latestTelemetryReader;
    }

    public Map<UUID, ActiveTagInfo> resolveActiveTags(Collection<UUID> linkedTagIds) {
        return activeTagLookup.findActiveTagsByIds(linkedTagIds);
    }

    public LinkedTelemetryView resolve(
            UUID linkedTagId,
            Double discrepancyDelta,
            Double manualNumeric,
            Map<UUID, ActiveTagInfo> activeById,
            Map<TagScopeKey, LiveTagSnapshot> snapshots) {
        if (linkedTagId == null) {
            return null;
        }
        ActiveTagInfo tag = activeById.get(linkedTagId);
        if (tag == null) {
            return null;
        }
        TagScopeKey key = new TagScopeKey(tag.siteId(), tag.lineId(), tag.tagCode());
        LiveTagSnapshot snapshot = snapshots.get(key);
        if (snapshot == null) {
            return LinkedTelemetryView.withoutSample(tag, discrepancyDelta, manualNumeric);
        }
        return LinkedTelemetryView.fromSnapshot(tag, snapshot, discrepancyDelta, manualNumeric);
    }

    public Map<TagScopeKey, LiveTagSnapshot> snapshotsForScope(String siteId, String lineId) {
        return latestTelemetryReader.findLatestForScope(siteId, lineId);
    }
}
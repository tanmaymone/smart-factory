package com.factory.central.logbook.web.dto;

import com.factory.central.ingestion.LatestTelemetryReader.LiveTagSnapshot;
import com.factory.central.logbook.service.DiscrepancyEvaluator;
import com.factory.central.logbook.service.DiscrepancyEvaluator.DiscrepancyResult;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import java.time.Instant;
import java.util.UUID;

public record LinkedTelemetryView(
        UUID tagId,
        String tagCode,
        Object liveValue,
        Double liveNumericValue,
        String liveQuality,
        Instant liveTimestamp,
        Long ageMs,
        boolean stale,
        String staleReason,
        Double discrepancyDelta,
        boolean discrepancyFlag,
        String discrepancySuppressedReason) {

    public static LinkedTelemetryView withoutSample(
            ActiveTagInfo tag, Double discrepancyDelta, Double manualNumeric) {
        DiscrepancyResult result = DiscrepancyEvaluator.evaluate(
                manualNumeric, discrepancyDelta, null, null, false, null);
        return new LinkedTelemetryView(
                tag.id(),
                tag.tagCode(),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                discrepancyDelta,
                result.discrepancyFlag(),
                result.suppressedReason());
    }

    public static LinkedTelemetryView fromSnapshot(
            ActiveTagInfo tag,
            LiveTagSnapshot snapshot,
            Double discrepancyDelta,
            Double manualNumeric) {
        DiscrepancyResult result = DiscrepancyEvaluator.evaluate(
                manualNumeric,
                discrepancyDelta,
                snapshot.numericValue(),
                snapshot.quality(),
                snapshot.stale(),
                snapshot.value());
        return new LinkedTelemetryView(
                tag.id(),
                tag.tagCode(),
                snapshot.value(),
                snapshot.numericValue(),
                snapshot.quality(),
                snapshot.timestamp(),
                snapshot.ageMs(),
                snapshot.stale(),
                snapshot.staleReason(),
                discrepancyDelta,
                result.discrepancyFlag(),
                result.suppressedReason());
    }
}
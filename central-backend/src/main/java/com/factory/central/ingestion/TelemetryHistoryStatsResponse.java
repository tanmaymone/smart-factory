package com.factory.central.ingestion;

import java.time.Instant;
import java.util.List;

public record TelemetryHistoryStatsResponse(
        Instant from,
        Instant to,
        String interval,
        int sampleCount,
        Double min,
        Instant minAt,
        Double max,
        Instant maxAt,
        Double avg,
        Double stdDev,
        int badQualityCount,
        List<TelemetrySeriesBucket> buckets) {

    public static TelemetryHistoryStatsResponse of(
            Instant from,
            Instant to,
            String interval,
            TelemetrySeriesSummary summary,
            List<TelemetrySeriesBucket> buckets) {
        return new TelemetryHistoryStatsResponse(
                from,
                to,
                interval,
                summary.sampleCount(),
                summary.min(),
                summary.minAt(),
                summary.max(),
                summary.maxAt(),
                summary.avg(),
                summary.stdDev(),
                summary.badQualityCount(),
                buckets);
    }
}
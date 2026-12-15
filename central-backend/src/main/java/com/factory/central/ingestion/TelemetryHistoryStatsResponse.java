package com.factory.central.ingestion;

import com.factory.central.trend.NumericSeriesBucket;
import com.factory.central.trend.NumericSeriesSummary;
import java.time.Instant;
import java.util.List;

public record TelemetryHistoryStatsResponse(
        Instant from,
        Instant to,
        String interval,
        int sampleCount,
        Double max,
        Double avg,
        Double stdDev,
        List<NumericSeriesBucket> buckets) {

    public static TelemetryHistoryStatsResponse of(
            Instant from,
            Instant to,
            String interval,
            NumericSeriesSummary summary,
            List<NumericSeriesBucket> buckets) {
        return new TelemetryHistoryStatsResponse(
                from,
                to,
                interval,
                summary.sampleCount(),
                summary.max(),
                summary.avg(),
                summary.stdDev(),
                buckets);
    }
}
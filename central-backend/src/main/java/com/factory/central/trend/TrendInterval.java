package com.factory.central.trend;

import java.time.Duration;

/** Whitelisted bucket width for trend stats (Timescale {@code time_bucket}). */
public record TrendInterval(String token, Duration duration, String postgresInterval) {

    public static final int MAX_BUCKETS = 1000;

    public long estimatedBucketCount(java.time.Instant from, java.time.Instant to) {
        long windowMs = Duration.between(from, to).toMillis();
        if (windowMs <= 0) {
            return 0;
        }
        long intervalMs = duration.toMillis();
        return (windowMs + intervalMs - 1) / intervalMs;
    }

    public void assertBucketCap(java.time.Instant from, java.time.Instant to) {
        long count = estimatedBucketCount(from, to);
        if (count > MAX_BUCKETS) {
            throw new TrendIntervalException(
                    "interval too small for the selected window; use a wider interval (max "
                            + MAX_BUCKETS
                            + " buckets)");
        }
    }
}
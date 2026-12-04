package com.factory.central.batchai.math;

import com.factory.central.batchai.web.dto.BatchDriftDtos.MetricDriftDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;

public final class BatchDriftCalculator {

    private static final double ROBUST_DIVISOR = 2.5631031311;
    private static final double ZERO_SPREAD_EPSILON = 1e-9;
    private static final double ZERO_MEDIAN_EPSILON = 1e-6;

    private BatchDriftCalculator() {}

    public static MetricDriftDto computeMetric(Double liveValue, QuantileBandDto band, boolean suppressed) {
        if (suppressed) {
            return new MetricDriftDto(liveValue, bandP(band, 10), bandP(band, 50), bandP(band, 90), null, null, null, "SUPPRESSED");
        }
        if (liveValue == null || !Double.isFinite(liveValue)) {
            return new MetricDriftDto(
                    liveValue,
                    bandP(band, 10),
                    bandP(band, 50),
                    bandP(band, 90),
                    null,
                    null,
                    null,
                    "NO_LIVE_METRIC");
        }
        Double p10 = bandP(band, 10);
        Double p50 = bandP(band, 50);
        Double p90 = bandP(band, 90);
        if (p10 == null || p50 == null || p90 == null) {
            return new MetricDriftDto(liveValue, p10, p50, p90, null, null, null, "NO_ENVELOPE");
        }
        double spread = p90 - p10;
        double delta = liveValue - p50;
        if (spread <= ZERO_SPREAD_EPSILON) {
            return new MetricDriftDto(
                    liveValue,
                    p10,
                    p50,
                    p90,
                    delta,
                    null,
                    Math.abs(delta) > ZERO_MEDIAN_EPSILON,
                    "ZERO_VARIANCE");
        }
        double sigma = spread / ROBUST_DIVISOR;
        double z = (liveValue - p50) / sigma;
        if (!Double.isFinite(z)) {
            return new MetricDriftDto(liveValue, p10, p50, p90, delta, null, liveValue < p10 || liveValue > p90, "OK");
        }
        return new MetricDriftDto(liveValue, p10, p50, p90, delta, z, liveValue < p10 || liveValue > p90, "OK");
    }

    public static MetricDriftDto suppressedDuration() {
        return new MetricDriftDto(null, null, null, null, null, null, null, "SUPPRESSED");
    }

    public static MetricDriftDto noEnvelopeDuration(Double liveValue, Double p50) {
        return new MetricDriftDto(liveValue, null, p50, null, liveValue != null && p50 != null ? liveValue - p50 : null, null, null, "NO_ENVELOPE");
    }

    private static Double bandP(QuantileBandDto band, int which) {
        if (band == null) {
            return null;
        }
        return switch (which) {
            case 10 -> band.p10();
            case 50 -> band.p50();
            case 90 -> band.p90();
            default -> null;
        };
    }
}
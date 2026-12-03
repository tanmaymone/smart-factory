package com.factory.central.logbook.service;

public final class DiscrepancyEvaluator {

    public static final String NO_THRESHOLD = "NO_THRESHOLD";
    public static final String LIVE_UNAVAILABLE = "LIVE_UNAVAILABLE";
    public static final String TELEMETRY_STALE = "TELEMETRY_STALE";
    public static final String QUALITY_NOT_GOOD = "QUALITY_NOT_GOOD";
    public static final String LIVE_NON_NUMERIC = "LIVE_NON_NUMERIC";
    public static final String MANUAL_VALUE_MISSING = "MANUAL_VALUE_MISSING";

    private DiscrepancyEvaluator() {}

    public record DiscrepancyResult(boolean discrepancyFlag, String suppressedReason) {}

    public static DiscrepancyResult evaluate(
            Double manualNumeric,
            Double discrepancyDelta,
            Double liveNumeric,
            String liveQuality,
            boolean stale,
            Object liveValue) {
        if (discrepancyDelta == null || !Double.isFinite(discrepancyDelta) || discrepancyDelta <= 0) {
            return new DiscrepancyResult(false, NO_THRESHOLD);
        }
        if (liveValue == null && liveQuality == null && liveNumeric == null) {
            return new DiscrepancyResult(false, LIVE_UNAVAILABLE);
        }
        if (stale) {
            return new DiscrepancyResult(false, TELEMETRY_STALE);
        }
        if (liveQuality == null || !"GOOD".equalsIgnoreCase(liveQuality.trim())) {
            return new DiscrepancyResult(false, QUALITY_NOT_GOOD);
        }
        if (liveNumeric == null || !Double.isFinite(liveNumeric)) {
            return new DiscrepancyResult(false, LIVE_NON_NUMERIC);
        }
        if (manualNumeric == null || !Double.isFinite(manualNumeric)) {
            return new DiscrepancyResult(false, MANUAL_VALUE_MISSING);
        }
        boolean flag = Math.abs(manualNumeric - liveNumeric) > discrepancyDelta;
        return new DiscrepancyResult(flag, null);
    }
}
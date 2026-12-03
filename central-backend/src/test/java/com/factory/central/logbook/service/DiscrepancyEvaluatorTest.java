package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M57")
class DiscrepancyEvaluatorTest {

    @Test
    void sfM5701DiscrepancyMatrix() {
        assertScenario(15.0, 2.0, 10.0, "GOOD", false, 10.0, true, null);
        assertScenario(15.0, 2.0, 13.0, "GOOD", false, 13.0, false, null);
        assertScenario(15.0, 2.0, 10.0, "GOOD", true, 10.0, false, DiscrepancyEvaluator.TELEMETRY_STALE);
        assertScenario(15.0, 2.0, 10.0, "GOOD", false, 10.0, true, null);
        assertScenario(15.0, 2.0, 10.0, "BAD", false, 10.0, false, DiscrepancyEvaluator.QUALITY_NOT_GOOD);
        assertScenario(15.0, 2.0, 10.0, "UNCERTAIN", false, 10.0, false, DiscrepancyEvaluator.QUALITY_NOT_GOOD);
        assertScenario(null, 2.0, 10.0, "GOOD", false, "OK", false, DiscrepancyEvaluator.MANUAL_VALUE_MISSING);
        assertScenario(15.0, 2.0, null, "GOOD", false, "RUNNING", false, DiscrepancyEvaluator.LIVE_NON_NUMERIC);
        assertScenario(15.0, null, 10.0, "GOOD", false, 10.0, false, DiscrepancyEvaluator.NO_THRESHOLD);
        assertScenario(15.0, 2.0, null, null, false, null, false, DiscrepancyEvaluator.LIVE_UNAVAILABLE);
    }

    private static void assertScenario(
            Double manual,
            Double delta,
            Double liveNumeric,
            String quality,
            boolean stale,
            Object liveValue,
            boolean expectedFlag,
            String expectedSuppressed) {
        var result = DiscrepancyEvaluator.evaluate(manual, delta, liveNumeric, quality, stale, liveValue);
        assertThat(result.discrepancyFlag()).isEqualTo(expectedFlag);
        assertThat(result.suppressedReason()).isEqualTo(expectedSuppressed);
    }
}
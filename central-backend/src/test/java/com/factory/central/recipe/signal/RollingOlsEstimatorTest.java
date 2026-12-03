package com.factory.central.recipe.signal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M62")
class RollingOlsEstimatorTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void linearRampQuadraticModeMatchesAnalyticDerivatives() {
        List<RollingOlsEstimator.SamplePoint> samples = rampSamples(5, 2.0, 20.0, 0.5);
        RollingOlsEstimator.EstimateResult est =
                RollingOlsEstimator.estimate(samples, DerivativeMode.QUADRATIC, 5, 3);
        assertThat(est.valid()).isTrue();
        assertThat(est.filteredValue()).isCloseTo(20.0 + 0.5 * 8.0, within(1e-9));
        assertThat(est.d1Value()).isCloseTo(0.5, within(1e-9));
        assertThat(est.d2Value()).isCloseTo(0.0, within(1e-9));
        assertThat(est.r2()).isGreaterThan(0.999999);
    }

    @Test
    void linearRampLinearModeNeedsThreeSamples() {
        List<RollingOlsEstimator.SamplePoint> two = rampSamples(2, 2.0, 20.0, 0.5);
        assertThat(RollingOlsEstimator.estimate(two, DerivativeMode.LINEAR, 5, 3).valid()).isFalse();

        List<RollingOlsEstimator.SamplePoint> three = rampSamples(3, 2.0, 20.0, 0.5);
        RollingOlsEstimator.EstimateResult est =
                RollingOlsEstimator.estimate(three, DerivativeMode.LINEAR, 5, 3);
        assertThat(est.valid()).isTrue();
        assertThat(est.d1Value()).isCloseTo(0.5, within(1e-9));
        assertThat(est.d2Value()).isNull();
        assertThat(est.r2()).isGreaterThan(0.999999);
    }

    @Test
    void parabolicRampRecoversPositiveD2() {
        List<RollingOlsEstimator.SamplePoint> samples = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            double t = i * 2.0;
            double y = 50.0 + 0.2 * t + 0.05 * t * t;
            samples.add(new RollingOlsEstimator.SamplePoint(T0.plusSeconds((long) t), y));
        }
        RollingOlsEstimator.EstimateResult est =
                RollingOlsEstimator.estimate(samples, DerivativeMode.QUADRATIC, 5, 3);
        assertThat(est.valid()).isTrue();
        assertThat(est.d2Value()).isCloseTo(0.10, within(1e-5));
        assertThat(est.r2()).isGreaterThan(0.99999);
    }

    @Test
    void flatWindowReturnsZeroDerivativesAndUnitR2() {
        List<RollingOlsEstimator.SamplePoint> samples = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            samples.add(new RollingOlsEstimator.SamplePoint(T0.plusSeconds(i * 2L), 50.0));
        }
        RollingOlsEstimator.EstimateResult est =
                RollingOlsEstimator.estimate(samples, DerivativeMode.QUADRATIC, 5, 3);
        assertThat(est.valid()).isTrue();
        assertThat(est.d1Value()).isEqualTo(0.0);
        assertThat(est.d2Value()).isEqualTo(0.0);
        assertThat(est.r2()).isEqualTo(1.0);
    }

    @Test
    void illConditionedWhenTimestampsCollapse() {
        List<RollingOlsEstimator.SamplePoint> samples = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            samples.add(new RollingOlsEstimator.SamplePoint(T0, 50.0 + i * 0.01));
        }
        RollingOlsEstimator.EstimateResult est =
                RollingOlsEstimator.estimate(samples, DerivativeMode.QUADRATIC, 5, 3);
        assertThat(est.valid()).isFalse();
        assertThat(est.failureReason()).isEqualTo("ILL_CONDITIONED_WINDOW");
    }

    private static List<RollingOlsEstimator.SamplePoint> rampSamples(
            int count, double stepSec, double intercept, double slope) {
        List<RollingOlsEstimator.SamplePoint> samples = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double t = i * stepSec;
            samples.add(new RollingOlsEstimator.SamplePoint(T0.plusMillis((long) (t * 1000)), intercept + slope * t));
        }
        return samples;
    }
}
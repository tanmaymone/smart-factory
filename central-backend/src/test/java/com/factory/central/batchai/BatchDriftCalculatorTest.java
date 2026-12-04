package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.factory.central.batchai.math.BatchDriftCalculator;
import com.factory.central.batchai.web.dto.BatchDriftDtos.MetricDriftDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M64")
class BatchDriftCalculatorTest {

    private static final double ROBUST = 2.5631031311;

    @Test
    void zeroVarianceSpreadSuppressesZScoreButKeepsDelta() {
        QuantileBandDto band = new QuantileBandDto(1, 50.0, 50.0, 50.0, 50.0, 0.0);
        MetricDriftDto metric = BatchDriftCalculator.computeMetric(55.0, band, false);
        assertThat(metric.varianceStatus()).isEqualTo("ZERO_VARIANCE");
        assertThat(metric.zScore()).isNull();
        assertThat(metric.deltaFromMedian()).isCloseTo(5.0, within(1e-9));
        assertThat(metric.outsideEnvelope()).isTrue();
    }

    @Test
    void robustZScoreUsesP10P90Spread() {
        QuantileBandDto band = new QuantileBandDto(3, 78.4, 80.0, 83.2, 80.8, 2.5);
        double sigma = (83.2 - 78.4) / ROBUST;
        double expectedZ = (81.0 - 80.0) / sigma;
        MetricDriftDto metric = BatchDriftCalculator.computeMetric(81.0, band, false);
        assertThat(metric.varianceStatus()).isEqualTo("OK");
        assertThat(metric.zScore()).isCloseTo(expectedZ, within(1e-6));
    }

    @Test
    void suppressedMetricClearsZScore() {
        QuantileBandDto band = new QuantileBandDto(3, 78.4, 80.0, 83.2, 80.8, 2.5);
        MetricDriftDto metric = BatchDriftCalculator.computeMetric(81.0, band, true);
        assertThat(metric.varianceStatus()).isEqualTo("SUPPRESSED");
        assertThat(metric.zScore()).isNull();
    }

    @Test
    void nullLiveMetricWhenValueNonFinite() {
        QuantileBandDto band = new QuantileBandDto(3, 78.4, 80.0, 83.2, 80.8, 2.5);
        MetricDriftDto metric = BatchDriftCalculator.computeMetric(Double.NaN, band, false);
        assertThat(metric.varianceStatus()).isEqualTo("NO_LIVE_METRIC");
        assertThat(metric.zScore()).isNull();
    }

    @Test
    void noLiveMetricForNullDerivativeWhileValueComputes() {
        QuantileBandDto band = new QuantileBandDto(1, 50.0, 50.0, 50.0, 50.0, 0.0);
        MetricDriftDto d2 = BatchDriftCalculator.computeMetric(null, band, false);
        assertThat(d2.varianceStatus()).isEqualTo("NO_LIVE_METRIC");
        assertThat(d2.zScore()).isNull();
    }
}
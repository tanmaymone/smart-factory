package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.factory.central.batchai.math.QuantileBandCalculator;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M64")
class QuantileBandCalculatorTest {

    @Test
    void n1CollapsesBandsToSingleSample() {
        QuantileBandDto band = QuantileBandCalculator.compute(List.of(42.0));
        assertThat(band.sampleCount()).isEqualTo(1);
        assertThat(band.p10()).isEqualTo(42.0);
        assertThat(band.p50()).isEqualTo(42.0);
        assertThat(band.p90()).isEqualTo(42.0);
        assertThat(band.mean()).isEqualTo(42.0);
        assertThat(band.stdDev()).isEqualTo(0.0);
    }

    @Test
    void n2InterpolatesType7Percentiles() {
        QuantileBandDto band = QuantileBandCalculator.compute(List.of(10.0, 20.0));
        assertThat(band.sampleCount()).isEqualTo(2);
        assertThat(band.p10()).isCloseTo(11.0, within(1e-9));
        assertThat(band.p50()).isCloseTo(15.0, within(1e-9));
        assertThat(band.p90()).isCloseTo(19.0, within(1e-9));
        assertThat(band.mean()).isCloseTo(15.0, within(1e-9));
    }

    @Test
    void n3GoldenSourceEnvelopesMatchPlan() {
        QuantileBandDto temp = QuantileBandCalculator.compute(List.of(78.0, 80.0, 84.0));
        assertThat(temp.p10()).isCloseTo(78.4, within(1e-9));
        assertThat(temp.p50()).isCloseTo(80.0, within(1e-9));
        assertThat(temp.p90()).isCloseTo(83.2, within(1e-9));

        QuantileBandDto duration = QuantileBandCalculator.compute(List.of(100.0, 120.0, 140.0));
        assertThat(duration.p10()).isCloseTo(104.0, within(1e-9));
        assertThat(duration.p50()).isCloseTo(120.0, within(1e-9));
        assertThat(duration.p90()).isCloseTo(136.0, within(1e-9));
    }

    @Test
    void ignoresNonFiniteSamples() {
        QuantileBandDto band = QuantileBandCalculator.compute(java.util.Arrays.asList(null, Double.NaN, 5.0));
        assertThat(band.sampleCount()).isEqualTo(1);
        assertThat(band.p50()).isEqualTo(5.0);
    }
}
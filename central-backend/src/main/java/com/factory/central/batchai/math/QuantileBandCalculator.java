package com.factory.central.batchai.math;

import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public final class QuantileBandCalculator {

    private static final double[] PERCENTILES = {0.10, 0.50, 0.90};

    private QuantileBandCalculator() {}

    public static QuantileBandDto compute(List<Double> samples) {
        double[] finite = samples == null
                ? new double[0]
                : samples.stream()
                        .filter(Objects::nonNull)
                        .filter(Double::isFinite)
                        .mapToDouble(Double::doubleValue)
                        .toArray();
        if (finite.length == 0) {
            return new QuantileBandDto(0, null, null, null, null, null);
        }
        Arrays.sort(finite);
        int n = finite.length;
        if (n == 1) {
            double v = finite[0];
            return new QuantileBandDto(1, v, v, v, v, 0.0);
        }
        double mean = Arrays.stream(finite).average().orElse(0.0);
        double variance = 0.0;
        for (double v : finite) {
            double d = v - mean;
            variance += d * d;
        }
        variance /= n;
        double stdDev = Math.sqrt(variance);
        return new QuantileBandDto(
                n,
                percentile(finite, 0.10),
                percentile(finite, 0.50),
                percentile(finite, 0.90),
                mean,
                stdDev);
    }

    public static List<Double> finiteSamples(List<Double> samples) {
        if (samples == null) {
            return List.of();
        }
        return samples.stream().filter(Objects::nonNull).filter(Double::isFinite).collect(Collectors.toList());
    }

    static double percentile(double[] sorted, double p) {
        int n = sorted.length;
        if (n == 0) {
            return Double.NaN;
        }
        if (n == 1) {
            return sorted[0];
        }
        double h = p * (n - 1);
        int lo = (int) Math.floor(h);
        int hi = (int) Math.ceil(h);
        if (lo == hi) {
            return sorted[lo];
        }
        return sorted[lo] + (h - lo) * (sorted[hi] - sorted[lo]);
    }
}
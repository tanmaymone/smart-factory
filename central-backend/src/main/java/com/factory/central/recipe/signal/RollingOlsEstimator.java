package com.factory.central.recipe.signal;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

final class RollingOlsEstimator {

    private static final double MIN_SPAN_SEC = 1e-3;
    private static final double MIN_DET_REL = 1e-10;

    private RollingOlsEstimator() {}

    record SamplePoint(Instant timestamp, double value) {}

    record EstimateResult(
            boolean valid,
            Double filteredValue,
            Double d1Value,
            Double d2Value,
            Double r2,
            String failureReason) {}

    static EstimateResult estimate(List<SamplePoint> samples, DerivativeMode mode, int minQuadratic, int minLinear) {
        int n = samples.size();
        int required = mode == DerivativeMode.QUADRATIC ? minQuadratic : minLinear;
        if (n < required) {
            return new EstimateResult(false, null, null, null, null, "INSUFFICIENT_SAMPLES");
        }
        Instant tRef = samples.get(n - 1).timestamp();
        Instant t0 = samples.getFirst().timestamp();
        double spanSec = Duration.between(t0, tRef).toNanos() / 1e9;
        if (spanSec < MIN_SPAN_SEC) {
            return new EstimateResult(false, null, null, null, null, "ILL_CONDITIONED_WINDOW");
        }

        double[] tau = new double[n];
        double[] y = new double[n];
        double sumY = 0;
        for (int i = 0; i < n; i++) {
            SamplePoint p = samples.get(i);
            double u = Duration.between(tRef, p.timestamp()).toNanos() / 1e9;
            tau[i] = u / spanSec;
            y[i] = p.value;
            sumY += y[i];
        }
        double meanY = sumY / n;
        double ssTot = 0;
        for (int i = 0; i < n; i++) {
            double d = y[i] - meanY;
            ssTot += d * d;
        }
        double epsVar = 1e-12 * Math.max(1.0, meanY * meanY);
        if (ssTot <= epsVar) {
            Double d2 = mode == DerivativeMode.QUADRATIC ? 0.0 : null;
            return new EstimateResult(true, meanY, 0.0, d2, 1.0, null);
        }

        double s0 = n;
        double s1 = 0, s2 = 0, s3 = 0, s4 = 0;
        double y0 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < n; i++) {
            double t = tau[i];
            double t2 = t * t;
            s1 += t;
            s2 += t2;
            s3 += t2 * t;
            s4 += t2 * t2;
            y0 += y[i];
            y1 += t * y[i];
            if (mode == DerivativeMode.QUADRATIC) {
                y2 += t2 * y[i];
            }
        }

        if (mode == DerivativeMode.LINEAR) {
            double d = s0 * s2 - s1 * s1;
            if (s2 <= 0 || d / (s0 * s2) <= MIN_DET_REL) {
                return new EstimateResult(false, null, null, null, null, "ILL_CONDITIONED_WINDOW");
            }
            double beta0 = (s2 * y0 - s1 * y1) / d;
            double beta1 = (s0 * y1 - s1 * y0) / d;
            double filtered = beta0;
            double d1 = beta1 / spanSec;
            if (!Double.isFinite(filtered) || !Double.isFinite(d1)) {
                return new EstimateResult(false, null, null, null, null, "ILL_CONDITIONED_WINDOW");
            }
            double r2 = goodnessOfFit(y, tau, filtered, beta1, 0, ssTot, false);
            return new EstimateResult(true, filtered, d1, null, r2, null);
        }

        double c00 = s2 * s4 - s3 * s3;
        double c01 = -(s1 * s4 - s2 * s3);
        double c02 = s1 * s3 - s2 * s2;
        double c11 = s0 * s4 - s2 * s2;
        double c12 = -(s0 * s3 - s1 * s2);
        double c22 = s0 * s2 - s1 * s1;
        double det = s0 * c00 + s1 * c01 + s2 * c02;
        if (s2 <= 0 || s4 <= 0 || det / (s0 * s2 * s4) <= MIN_DET_REL) {
            return new EstimateResult(false, null, null, null, null, "ILL_CONDITIONED_WINDOW");
        }
        double beta0 = (c00 * y0 + c01 * y1 + c02 * y2) / det;
        double beta1 = (c01 * y0 + c11 * y1 + c12 * y2) / det;
        double beta2 = (c02 * y0 + c12 * y1 + c22 * y2) / det;
        double filtered = beta0;
        double d1 = beta1 / spanSec;
        double d2 = 2 * beta2 / (spanSec * spanSec);
        if (!Double.isFinite(filtered) || !Double.isFinite(d1) || !Double.isFinite(d2)) {
            return new EstimateResult(false, null, null, null, null, "ILL_CONDITIONED_WINDOW");
        }
        double r2 = goodnessOfFit(y, tau, filtered, beta1, beta2, ssTot, true);
        return new EstimateResult(true, filtered, d1, d2, r2, null);
    }

    private static double goodnessOfFit(
            double[] y, double[] tau, double beta0, double beta1, double beta2, double ssTot, boolean quadratic) {
        double ssRes = 0;
        for (int i = 0; i < y.length; i++) {
            double pred = beta0 + beta1 * tau[i] + (quadratic ? beta2 * tau[i] * tau[i] : 0);
            double err = y[i] - pred;
            ssRes += err * err;
        }
        double r2 = 1.0 - ssRes / ssTot;
        return Math.max(0.0, Math.min(1.0, r2));
    }
}
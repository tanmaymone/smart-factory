package com.factory.central.recipe;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.recipe")
public class RecipeProperties {

    private final Rule rule = new Rule();
    private final Signal signal = new Signal();

    public Rule getRule() {
        return rule;
    }

    public Signal getSignal() {
        return signal;
    }

    public static class Signal {
        private String defaultMode = "QUADRATIC";
        private int windowSec = 60;
        private int maxSamples = 120;
        private int minSamplesQuadratic = 5;
        private int minSamplesLinear = 3;
        private long maxGapMs = 15_000L;
        private long maxLiveSkewMs = 30_000L;
        private long maxFutureSkewMs = 5_000L;
        private int maxTrackedTagsPerLine = 64;
        private long sseMinIntervalMs = 1_000L;
        private double deadbandWarningSpanRatio = 0.02;
        private double deadbandWarningToleranceRatio = 0.5;
        private double deadbandWarningMaxMinD1 = 0.1;

        public String getDefaultMode() {
            return defaultMode == null || defaultMode.isBlank() ? "QUADRATIC" : defaultMode.trim().toUpperCase();
        }

        public void setDefaultMode(String defaultMode) {
            this.defaultMode = defaultMode;
        }

        public int getWindowSec() {
            int v = windowSec;
            if (v < 5) {
                return 5;
            }
            return Math.min(v, 600);
        }

        public void setWindowSec(int windowSec) {
            this.windowSec = windowSec;
        }

        public int getMaxSamples() {
            int v = maxSamples;
            if (v < 10) {
                return 10;
            }
            return Math.min(v, 1000);
        }

        public void setMaxSamples(int maxSamples) {
            this.maxSamples = maxSamples;
        }

        public int getMinSamplesQuadratic() {
            return Math.max(5, minSamplesQuadratic);
        }

        public void setMinSamplesQuadratic(int minSamplesQuadratic) {
            this.minSamplesQuadratic = minSamplesQuadratic;
        }

        public int getMinSamplesLinear() {
            return Math.max(3, minSamplesLinear);
        }

        public void setMinSamplesLinear(int minSamplesLinear) {
            this.minSamplesLinear = minSamplesLinear;
        }

        public long getMaxGapMs() {
            return maxGapMs < 1 ? 15_000L : maxGapMs;
        }

        public void setMaxGapMs(long maxGapMs) {
            this.maxGapMs = maxGapMs;
        }

        public long getMaxLiveSkewMs() {
            return maxLiveSkewMs < 1 ? 30_000L : maxLiveSkewMs;
        }

        public void setMaxLiveSkewMs(long maxLiveSkewMs) {
            this.maxLiveSkewMs = maxLiveSkewMs;
        }

        public long getMaxFutureSkewMs() {
            return maxFutureSkewMs < 1 ? 5_000L : maxFutureSkewMs;
        }

        public void setMaxFutureSkewMs(long maxFutureSkewMs) {
            this.maxFutureSkewMs = maxFutureSkewMs;
        }

        public int getMaxTrackedTagsPerLine() {
            int v = maxTrackedTagsPerLine;
            if (v < 1) {
                return 64;
            }
            return Math.min(v, 256);
        }

        public void setMaxTrackedTagsPerLine(int maxTrackedTagsPerLine) {
            this.maxTrackedTagsPerLine = maxTrackedTagsPerLine;
        }

        public long getSseMinIntervalMs() {
            return sseMinIntervalMs < 0 ? 1_000L : sseMinIntervalMs;
        }

        public void setSseMinIntervalMs(long sseMinIntervalMs) {
            this.sseMinIntervalMs = sseMinIntervalMs;
        }

        public double getDeadbandWarningSpanRatio() {
            return deadbandWarningSpanRatio <= 0 ? 0.02 : deadbandWarningSpanRatio;
        }

        public void setDeadbandWarningSpanRatio(double deadbandWarningSpanRatio) {
            this.deadbandWarningSpanRatio = deadbandWarningSpanRatio;
        }

        public double getDeadbandWarningToleranceRatio() {
            return deadbandWarningToleranceRatio <= 0 ? 0.5 : deadbandWarningToleranceRatio;
        }

        public void setDeadbandWarningToleranceRatio(double deadbandWarningToleranceRatio) {
            this.deadbandWarningToleranceRatio = deadbandWarningToleranceRatio;
        }

        public double getDeadbandWarningMaxMinD1() {
            return deadbandWarningMaxMinD1 <= 0 ? 0.1 : deadbandWarningMaxMinD1;
        }

        public void setDeadbandWarningMaxMinD1(double deadbandWarningMaxMinD1) {
            this.deadbandWarningMaxMinD1 = deadbandWarningMaxMinD1;
        }
    }

    public static class Rule {
        private double defaultMinR2 = 0.70;
        private int circuitBreakerThreshold = 3;
        /** When recipe cooldownSeconds is 0, minimum spacing between auto dispatch attempts. */
        private int defaultRetryIntervalSec = 30;
        private int evalPoolSize = 2;
        private int evalQueueCapacity = 512;

        public double getDefaultMinR2() {
            double v = defaultMinR2;
            if (v < 0) {
                return 0;
            }
            return Math.min(v, 1.0);
        }

        public void setDefaultMinR2(double defaultMinR2) {
            this.defaultMinR2 = defaultMinR2;
        }

        public int getCircuitBreakerThreshold() {
            int v = circuitBreakerThreshold;
            return v < 1 ? 3 : v;
        }

        public void setCircuitBreakerThreshold(int circuitBreakerThreshold) {
            this.circuitBreakerThreshold = circuitBreakerThreshold;
        }

        public int getDefaultRetryIntervalSec() {
            int v = defaultRetryIntervalSec;
            if (v == 0) {
                return 0;
            }
            return v < 1 ? 30 : Math.min(v, 3600);
        }

        public void setDefaultRetryIntervalSec(int defaultRetryIntervalSec) {
            this.defaultRetryIntervalSec = defaultRetryIntervalSec;
        }

        public int getEvalPoolSize() {
            int v = evalPoolSize;
            return v < 1 ? 2 : Math.min(v, 8);
        }

        public void setEvalPoolSize(int evalPoolSize) {
            this.evalPoolSize = evalPoolSize;
        }

        public int getEvalQueueCapacity() {
            int v = evalQueueCapacity;
            return v < 64 ? 512 : Math.min(v, 4096);
        }

        public void setEvalQueueCapacity(int evalQueueCapacity) {
            this.evalQueueCapacity = evalQueueCapacity;
        }
    }
}

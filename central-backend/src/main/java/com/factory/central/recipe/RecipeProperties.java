package com.factory.central.recipe;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.recipe")
public class RecipeProperties {

    private boolean autoCommandEnabled;
    private boolean demoSeedEnabled;
    private final Rule rule = new Rule();
    private final Semantics semantics = new Semantics();
    private final Batch batch = new Batch();
    private final Signal signal = new Signal();
    private final Backtest backtest = new Backtest();

    public boolean isAutoCommandEnabled() {
        return autoCommandEnabled;
    }

    public void setAutoCommandEnabled(boolean autoCommandEnabled) {
        this.autoCommandEnabled = autoCommandEnabled;
    }

    public boolean isDemoSeedEnabled() {
        return demoSeedEnabled;
    }

    public void setDemoSeedEnabled(boolean demoSeedEnabled) {
        this.demoSeedEnabled = demoSeedEnabled;
    }

    public Rule getRule() {
        return rule;
    }

    public Semantics getSemantics() {
        return semantics;
    }

    public Batch getBatch() {
        return batch;
    }

    public Signal getSignal() {
        return signal;
    }

    public Backtest getBacktest() {
        return backtest;
    }

    public static class Semantics {
        private long maxUploadBytes = 2_097_152;
        private int maxRows = 2000;

        public long getMaxUploadBytes() {
            return maxUploadBytes < 1 ? 2_097_152 : maxUploadBytes;
        }

        public void setMaxUploadBytes(long maxUploadBytes) {
            this.maxUploadBytes = maxUploadBytes;
        }

        public int getMaxRows() {
            return maxRows < 1 ? 2000 : maxRows;
        }

        public void setMaxRows(int maxRows) {
            this.maxRows = maxRows;
        }
    }

    public static class Batch {
        private int defaultPageSize = 50;
        private int maxPageSize = 100;

        public int getDefaultPageSize() {
            return defaultPageSize < 1 ? 50 : defaultPageSize;
        }

        public void setDefaultPageSize(int defaultPageSize) {
            this.defaultPageSize = defaultPageSize;
        }

        public int getMaxPageSize() {
            return maxPageSize < 1 ? 100 : maxPageSize;
        }

        public void setMaxPageSize(int maxPageSize) {
            this.maxPageSize = maxPageSize;
        }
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
        private int maxTrackedTagsPerBatch = 64;
        private long persistMinIntervalMs = 1_000L;
        private int persistBatchSize = 200;
        private long persistFlushIntervalMs = 500L;
        private int persistQueueCapacity = 2000;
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

        public int getMaxTrackedTagsPerBatch() {
            int v = maxTrackedTagsPerBatch;
            if (v < 1) {
                return 64;
            }
            return Math.min(v, 256);
        }

        public void setMaxTrackedTagsPerBatch(int maxTrackedTagsPerBatch) {
            this.maxTrackedTagsPerBatch = maxTrackedTagsPerBatch;
        }

        public long getPersistMinIntervalMs() {
            return persistMinIntervalMs < 1 ? 1_000L : persistMinIntervalMs;
        }

        public void setPersistMinIntervalMs(long persistMinIntervalMs) {
            this.persistMinIntervalMs = persistMinIntervalMs;
        }

        public int getPersistBatchSize() {
            return persistBatchSize < 1 ? 200 : persistBatchSize;
        }

        public void setPersistBatchSize(int persistBatchSize) {
            this.persistBatchSize = persistBatchSize;
        }

        public long getPersistFlushIntervalMs() {
            return persistFlushIntervalMs < 1 ? 500L : persistFlushIntervalMs;
        }

        public void setPersistFlushIntervalMs(long persistFlushIntervalMs) {
            this.persistFlushIntervalMs = persistFlushIntervalMs;
        }

        public int getPersistQueueCapacity() {
            return persistQueueCapacity < 1 ? 2000 : persistQueueCapacity;
        }

        public void setPersistQueueCapacity(int persistQueueCapacity) {
            this.persistQueueCapacity = persistQueueCapacity;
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

    public static class Backtest {
        private int maxSamples = 50_000;
        private int maxWindowDays = 14;
        private int maxTriggerEvents = 1_000;
        private int queryTimeoutMs = 15_000;

        public int getMaxSamples() {
            int v = maxSamples;
            if (v < 1) {
                return 1;
            }
            return Math.min(v, 200_000);
        }

        public void setMaxSamples(int maxSamples) {
            this.maxSamples = maxSamples;
        }

        public int getMaxWindowDays() {
            int v = maxWindowDays;
            if (v < 1) {
                return 1;
            }
            return Math.min(v, 30);
        }

        public void setMaxWindowDays(int maxWindowDays) {
            this.maxWindowDays = maxWindowDays;
        }

        public int getMaxTriggerEvents() {
            int v = maxTriggerEvents;
            if (v < 1) {
                return 1;
            }
            return Math.min(v, 5_000);
        }

        public void setMaxTriggerEvents(int maxTriggerEvents) {
            this.maxTriggerEvents = maxTriggerEvents;
        }

        public int getQueryTimeoutMs() {
            int v = queryTimeoutMs;
            if (v < 1_000) {
                return 1_000;
            }
            return Math.min(v, 60_000);
        }

        public void setQueryTimeoutMs(int queryTimeoutMs) {
            this.queryTimeoutMs = queryTimeoutMs;
        }
    }

    public static class Rule {
        private double defaultMinR2 = 0.70;
        private int defaultProposalTtlSeconds = 300;
        private int maxRulesPerVersion = 64;
        private int circuitBreakerThreshold = 3;
        private long proposalSweepMs = 5_000L;
        private int proposalSweepBatchSize = 100;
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

        public int getDefaultProposalTtlSeconds() {
            int v = defaultProposalTtlSeconds;
            if (v < 15) {
                return 15;
            }
            return Math.min(v, 3600);
        }

        public void setDefaultProposalTtlSeconds(int defaultProposalTtlSeconds) {
            this.defaultProposalTtlSeconds = defaultProposalTtlSeconds;
        }

        public int getMaxRulesPerVersion() {
            return maxRulesPerVersion < 1 ? 64 : maxRulesPerVersion;
        }

        public void setMaxRulesPerVersion(int maxRulesPerVersion) {
            this.maxRulesPerVersion = maxRulesPerVersion;
        }

        public int getCircuitBreakerThreshold() {
            int v = circuitBreakerThreshold;
            return v < 1 ? 3 : v;
        }

        public void setCircuitBreakerThreshold(int circuitBreakerThreshold) {
            this.circuitBreakerThreshold = circuitBreakerThreshold;
        }

        public long getProposalSweepMs() {
            return proposalSweepMs < 1 ? 5_000L : proposalSweepMs;
        }

        public void setProposalSweepMs(long proposalSweepMs) {
            this.proposalSweepMs = proposalSweepMs;
        }

        public int getProposalSweepBatchSize() {
            return proposalSweepBatchSize < 1 ? 100 : proposalSweepBatchSize;
        }

        public void setProposalSweepBatchSize(int proposalSweepBatchSize) {
            this.proposalSweepBatchSize = proposalSweepBatchSize;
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
package com.factory.central.batchai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.batchai")
public class BatchAiProperties {

    private final Extraction extraction = new Extraction();
    private final Golden golden = new Golden();

    public Extraction getExtraction() {
        return extraction;
    }

    public Golden getGolden() {
        return golden;
    }

    public static class Extraction {
        private boolean lifecycleListenerEnabled = true;
        private int queryTimeoutMs = 15_000;
        private long maxTelemetryRowsPerQuery = 500_000L;
        private int maxLogbookReadingsPerPhase = 200;
        private long incrementalIntervalMs = 30_000L;

        public boolean isLifecycleListenerEnabled() {
            return lifecycleListenerEnabled;
        }

        public void setLifecycleListenerEnabled(boolean lifecycleListenerEnabled) {
            this.lifecycleListenerEnabled = lifecycleListenerEnabled;
        }

        public int getQueryTimeoutMs() {
            return queryTimeoutMs;
        }

        public void setQueryTimeoutMs(int queryTimeoutMs) {
            this.queryTimeoutMs = queryTimeoutMs;
        }

        public long getMaxTelemetryRowsPerQuery() {
            return maxTelemetryRowsPerQuery;
        }

        public void setMaxTelemetryRowsPerQuery(long maxTelemetryRowsPerQuery) {
            this.maxTelemetryRowsPerQuery = maxTelemetryRowsPerQuery;
        }

        public int getMaxLogbookReadingsPerPhase() {
            return maxLogbookReadingsPerPhase;
        }

        public void setMaxLogbookReadingsPerPhase(int maxLogbookReadingsPerPhase) {
            this.maxLogbookReadingsPerPhase = maxLogbookReadingsPerPhase;
        }

        public long getIncrementalIntervalMs() {
            return incrementalIntervalMs;
        }

        public void setIncrementalIntervalMs(long incrementalIntervalMs) {
            this.incrementalIntervalMs = incrementalIntervalMs;
        }
    }

    public static class Golden {
        private int maxSourceBatches = 50;

        public int getMaxSourceBatches() {
            return maxSourceBatches;
        }

        public void setMaxSourceBatches(int maxSourceBatches) {
            this.maxSourceBatches = maxSourceBatches;
        }
    }
}
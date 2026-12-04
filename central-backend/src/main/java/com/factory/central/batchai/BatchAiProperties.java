package com.factory.central.batchai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.batchai")
public class BatchAiProperties {

    private boolean enabled;
    private final Extraction extraction = new Extraction();
    private final Golden golden = new Golden();
    private final Llm llm = new Llm();
    private final Suggestions suggestions = new Suggestions();
    private final RateLimit rateLimit = new RateLimit();
    private final CircuitBreaker circuitBreaker = new CircuitBreaker();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Extraction getExtraction() {
        return extraction;
    }

    public Golden getGolden() {
        return golden;
    }

    public Llm getLlm() {
        return llm;
    }

    public Suggestions getSuggestions() {
        return suggestions;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public CircuitBreaker getCircuitBreaker() {
        return circuitBreaker;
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

    public static class Llm {
        private String provider = "LOCAL_OPENAI";
        private String baseUrl = "http://127.0.0.1:11434/v1";
        private String apiKey = "";
        private String modelId = "qwen2.5:14b";
        private String promptVersion = "m65-v1";
        private int connectTimeoutMs = 3000;
        private int timeoutMs = 15_000;
        private int maxTokens = 1024;
        private double temperature = 0.1;

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModelId() {
            return modelId;
        }

        public void setModelId(String modelId) {
            this.modelId = modelId;
        }

        public String getPromptVersion() {
            return promptVersion;
        }

        public void setPromptVersion(String promptVersion) {
            this.promptVersion = promptVersion;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(int timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = temperature;
        }
    }

    public static class Suggestions {
        private int ttlSeconds = 300;
        private long expirySweepMs = 5000;
        private int expirySweepBatchSize = 100;
        private int maxProposedActions = 5;
        private int recentRuleExecutionsLimit = 20;
        private int recentCommandsLimit = 20;
        private int recentLogbookReadingsLimit = 25;
        private int recentLookbackMinutes = 60;
        private int defaultPageSize = 20;
        private int maxPageSize = 100;

        public int getTtlSeconds() {
            return ttlSeconds;
        }

        public void setTtlSeconds(int ttlSeconds) {
            this.ttlSeconds = ttlSeconds;
        }

        public long getExpirySweepMs() {
            return expirySweepMs;
        }

        public void setExpirySweepMs(long expirySweepMs) {
            this.expirySweepMs = expirySweepMs;
        }

        public int getExpirySweepBatchSize() {
            return expirySweepBatchSize;
        }

        public void setExpirySweepBatchSize(int expirySweepBatchSize) {
            this.expirySweepBatchSize = expirySweepBatchSize;
        }

        public int getMaxProposedActions() {
            return maxProposedActions;
        }

        public void setMaxProposedActions(int maxProposedActions) {
            this.maxProposedActions = maxProposedActions;
        }

        public int getRecentRuleExecutionsLimit() {
            return recentRuleExecutionsLimit;
        }

        public void setRecentRuleExecutionsLimit(int recentRuleExecutionsLimit) {
            this.recentRuleExecutionsLimit = recentRuleExecutionsLimit;
        }

        public int getRecentCommandsLimit() {
            return recentCommandsLimit;
        }

        public void setRecentCommandsLimit(int recentCommandsLimit) {
            this.recentCommandsLimit = recentCommandsLimit;
        }

        public int getRecentLogbookReadingsLimit() {
            return recentLogbookReadingsLimit;
        }

        public void setRecentLogbookReadingsLimit(int recentLogbookReadingsLimit) {
            this.recentLogbookReadingsLimit = recentLogbookReadingsLimit;
        }

        public int getRecentLookbackMinutes() {
            return recentLookbackMinutes;
        }

        public void setRecentLookbackMinutes(int recentLookbackMinutes) {
            this.recentLookbackMinutes = recentLookbackMinutes;
        }

        public int getDefaultPageSize() {
            return defaultPageSize;
        }

        public void setDefaultPageSize(int defaultPageSize) {
            this.defaultPageSize = defaultPageSize;
        }

        public int getMaxPageSize() {
            return maxPageSize;
        }

        public void setMaxPageSize(int maxPageSize) {
            this.maxPageSize = maxPageSize;
        }
    }

    public static class RateLimit {
        private int maxRequestsPerBatchWindow = 5;
        private int windowSeconds = 60;
        private int maxTrackedBatches = 512;

        public int getMaxRequestsPerBatchWindow() {
            return maxRequestsPerBatchWindow;
        }

        public void setMaxRequestsPerBatchWindow(int maxRequestsPerBatchWindow) {
            this.maxRequestsPerBatchWindow = maxRequestsPerBatchWindow;
        }

        public int getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(int windowSeconds) {
            this.windowSeconds = windowSeconds;
        }

        public int getMaxTrackedBatches() {
            return maxTrackedBatches;
        }

        public void setMaxTrackedBatches(int maxTrackedBatches) {
            this.maxTrackedBatches = maxTrackedBatches;
        }
    }

    public static class CircuitBreaker {
        private int failureThreshold = 3;
        private long openDurationMs = 60_000;

        public int getFailureThreshold() {
            return failureThreshold;
        }

        public void setFailureThreshold(int failureThreshold) {
            this.failureThreshold = failureThreshold;
        }

        public long getOpenDurationMs() {
            return openDurationMs;
        }

        public void setOpenDurationMs(long openDurationMs) {
            this.openDurationMs = openDurationMs;
        }
    }
}
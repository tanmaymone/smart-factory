package com.factory.central.shiftreport;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.shiftreport")
public class ShiftReportProperties {

    private boolean enabled = false;
    private long sweepMs = 60_000;
    private long leaseMs = 120_000;
    private int maxLookbackHours = 36;
    private int maxAutoRetries = 5;
    private int maxTags = 64;
    private int maxReadings = 200;
    private int maxBatches = 20;
    private int discrepancyLookbackHours = 24;
    private int defaultPageSize = 20;
    private int maxPageSize = 100;
    private final Llm llm = new Llm();
    private final Mail mail = new Mail();
    private final RateLimit rateLimit = new RateLimit();
    private final CircuitBreaker circuitBreaker = new CircuitBreaker();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getSweepMs() {
        return sweepMs;
    }

    public void setSweepMs(long sweepMs) {
        this.sweepMs = sweepMs;
    }

    public long getLeaseMs() {
        return leaseMs;
    }

    public void setLeaseMs(long leaseMs) {
        this.leaseMs = leaseMs;
    }

    public int getMaxLookbackHours() {
        return maxLookbackHours;
    }

    public void setMaxLookbackHours(int maxLookbackHours) {
        this.maxLookbackHours = maxLookbackHours;
    }

    public int getMaxAutoRetries() {
        return maxAutoRetries;
    }

    public void setMaxAutoRetries(int maxAutoRetries) {
        this.maxAutoRetries = maxAutoRetries;
    }

    public int getMaxTags() {
        return maxTags;
    }

    public void setMaxTags(int maxTags) {
        this.maxTags = maxTags;
    }

    public int getMaxReadings() {
        return maxReadings;
    }

    public void setMaxReadings(int maxReadings) {
        this.maxReadings = maxReadings;
    }

    public int getMaxBatches() {
        return maxBatches;
    }

    public void setMaxBatches(int maxBatches) {
        this.maxBatches = maxBatches;
    }

    public int getDiscrepancyLookbackHours() {
        return discrepancyLookbackHours;
    }

    public void setDiscrepancyLookbackHours(int discrepancyLookbackHours) {
        this.discrepancyLookbackHours = discrepancyLookbackHours;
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

    public Llm getLlm() {
        return llm;
    }

    public Mail getMail() {
        return mail;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public CircuitBreaker getCircuitBreaker() {
        return circuitBreaker;
    }

    public static class Llm {
        private boolean enabled = false;
        private String provider = "LOCAL_OPENAI";
        private String baseUrl = "http://127.0.0.1:11434/v1";
        private String apiKey = "";
        private String modelId = "";
        private String promptVersion = "shiftreport-v1";
        private int connectTimeoutMs = 3_000;
        private int timeoutMs = 15_000;
        private int maxTokens = 1024;
        private double temperature = 0.1;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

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

    public static class Mail {
        private String from = "";
        private String host = "";
        private int port = 587;
        private String username = "";
        private String password = "";
        private boolean starttlsEnabled = true;
        private boolean sslEnabled = false;
        private int connectTimeoutMs = 5_000;
        private int readTimeoutMs = 10_000;
        private int writeTimeoutMs = 10_000;

        public String getFrom() {
            return from;
        }

        public void setFrom(String from) {
            this.from = from;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public boolean isStarttlsEnabled() {
            return starttlsEnabled;
        }

        public void setStarttlsEnabled(boolean starttlsEnabled) {
            this.starttlsEnabled = starttlsEnabled;
        }

        public boolean isSslEnabled() {
            return sslEnabled;
        }

        public void setSslEnabled(boolean sslEnabled) {
            this.sslEnabled = sslEnabled;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getWriteTimeoutMs() {
            return writeTimeoutMs;
        }

        public void setWriteTimeoutMs(int writeTimeoutMs) {
            this.writeTimeoutMs = writeTimeoutMs;
        }
    }

    public static class RateLimit {
        private int maxRequestsPerScheduleWindow = 4;
        private int windowSeconds = 3600;

        public int getMaxRequestsPerScheduleWindow() {
            return maxRequestsPerScheduleWindow;
        }

        public void setMaxRequestsPerScheduleWindow(int maxRequestsPerScheduleWindow) {
            this.maxRequestsPerScheduleWindow = maxRequestsPerScheduleWindow;
        }

        public int getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(int windowSeconds) {
            this.windowSeconds = windowSeconds;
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
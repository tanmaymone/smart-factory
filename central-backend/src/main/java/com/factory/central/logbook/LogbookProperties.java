package com.factory.central.logbook;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.logbook")
public class LogbookProperties {

    private String publicBaseUrl = "http://localhost:3000";
    private final WebAuthn webauthn = new WebAuthn();
    private final Enrollment enrollment = new Enrollment();
    private final Catalog catalog = new Catalog();
    private final Evidence evidence = new Evidence();
    private final StepUp stepUp = new StepUp();
    private final Qr qr = new Qr();
    private final Monitor monitor = new Monitor();
    private final Export export = new Export();
    private final Timeline timeline = new Timeline();
    private final Readings readings = new Readings();
    private final EvidenceReview evidenceReview = new EvidenceReview();

    public String getPublicBaseUrl() {
        return publicBaseUrl;
    }

    public void setPublicBaseUrl(String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    public WebAuthn getWebauthn() {
        return webauthn;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public Catalog getCatalog() {
        return catalog;
    }

    public Evidence getEvidence() {
        return evidence;
    }

    public StepUp getStepUp() {
        return stepUp;
    }

    public Qr getQr() {
        return qr;
    }

    public Monitor getMonitor() {
        return monitor;
    }

    public Export getExport() {
        return export;
    }

    public Timeline getTimeline() {
        return timeline;
    }

    public Readings getReadings() {
        return readings;
    }

    public EvidenceReview getEvidenceReview() {
        return evidenceReview;
    }

    public List<String> allowedOriginsList() {
        String raw = webauthn.getAllowedOrigins();
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return List.copyOf(out);
    }

    public static class WebAuthn {
        private String rpId = "localhost";
        private String rpName = "Smart Factory Round";
        private String allowedOrigins = "http://localhost:3000";
        private long challengeTtlSeconds = 120;
        private int maxPendingChallenges = 1024;

        public String getRpId() {
            return rpId;
        }

        public void setRpId(String rpId) {
            this.rpId = rpId;
        }

        public String getRpName() {
            return rpName;
        }

        public void setRpName(String rpName) {
            this.rpName = rpName;
        }

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }

        public long getChallengeTtlSeconds() {
            if (challengeTtlSeconds < 60) {
                return 60;
            }
            if (challengeTtlSeconds > 120) {
                return 120;
            }
            return challengeTtlSeconds;
        }

        public void setChallengeTtlSeconds(long challengeTtlSeconds) {
            this.challengeTtlSeconds = challengeTtlSeconds;
        }

        public int getMaxPendingChallenges() {
            return maxPendingChallenges < 1 ? 1024 : maxPendingChallenges;
        }

        public void setMaxPendingChallenges(int maxPendingChallenges) {
            this.maxPendingChallenges = maxPendingChallenges;
        }
    }

    public static class StepUp {
        private String cookieName = "SF_ROUND_STEPUP";
        private long ttlSeconds = 900;
        private String secret = "";

        public String getCookieName() {
            return cookieName == null || cookieName.isBlank() ? "SF_ROUND_STEPUP" : cookieName.trim();
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public long getTtlSeconds() {
            return ttlSeconds < 60 ? 900 : ttlSeconds;
        }

        public void setTtlSeconds(long ttlSeconds) {
            this.ttlSeconds = ttlSeconds;
        }

        public String getSecret() {
            return secret == null ? "" : secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }

    public static class Enrollment {
        private long tokenTtlSeconds = 900;

        public long getTokenTtlSeconds() {
            return tokenTtlSeconds;
        }

        public void setTokenTtlSeconds(long tokenTtlSeconds) {
            this.tokenTtlSeconds = tokenTtlSeconds;
        }
    }

    public static class Evidence {
        private long maxUploadBytes = 10_485_760;
        private int maxInputDimensionPx = 10_000;
        private long maxInputPixels = 16_000_000L;
        private int maxOutputDimensionPx = 1_600;
        private float jpegQuality = 0.82f;
        private int maxConcurrentTranscodes = 2;
        private long transcodeAcquireTimeoutMs = 5_000;

        public long getMaxUploadBytes() {
            return maxUploadBytes < 1 ? 10_485_760 : maxUploadBytes;
        }

        public void setMaxUploadBytes(long maxUploadBytes) {
            this.maxUploadBytes = maxUploadBytes;
        }

        public int getMaxInputDimensionPx() {
            return maxInputDimensionPx < 1 ? 10_000 : maxInputDimensionPx;
        }

        public void setMaxInputDimensionPx(int maxInputDimensionPx) {
            this.maxInputDimensionPx = maxInputDimensionPx;
        }

        public long getMaxInputPixels() {
            return maxInputPixels < 1 ? 16_000_000L : maxInputPixels;
        }

        public void setMaxInputPixels(long maxInputPixels) {
            this.maxInputPixels = maxInputPixels;
        }

        public int getMaxOutputDimensionPx() {
            return maxOutputDimensionPx < 1 ? 1_600 : maxOutputDimensionPx;
        }

        public void setMaxOutputDimensionPx(int maxOutputDimensionPx) {
            this.maxOutputDimensionPx = maxOutputDimensionPx;
        }

        public float getJpegQuality() {
            if (jpegQuality < 0.4f) {
                return 0.4f;
            }
            if (jpegQuality > 0.95f) {
                return 0.95f;
            }
            return jpegQuality;
        }

        public void setJpegQuality(float jpegQuality) {
            this.jpegQuality = jpegQuality;
        }

        public int getMaxConcurrentTranscodes() {
            if (maxConcurrentTranscodes < 1) {
                return 1;
            }
            if (maxConcurrentTranscodes > 4) {
                return 4;
            }
            return maxConcurrentTranscodes;
        }

        public void setMaxConcurrentTranscodes(int maxConcurrentTranscodes) {
            this.maxConcurrentTranscodes = maxConcurrentTranscodes;
        }

        public long getTranscodeAcquireTimeoutMs() {
            return transcodeAcquireTimeoutMs < 1 ? 5_000 : transcodeAcquireTimeoutMs;
        }

        public void setTranscodeAcquireTimeoutMs(long transcodeAcquireTimeoutMs) {
            this.transcodeAcquireTimeoutMs = transcodeAcquireTimeoutMs;
        }
    }

    public static class EvidenceReview {
        private boolean enabled = false;
        private String apiKey = "";
        private String modelId = "";
        private String baseUrl = "https://api.deepinfra.com/v1/openai";
        private int timeoutSeconds = 20;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getApiKey() {
            return apiKey == null ? "" : apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModelId() {
            return modelId == null ? "" : modelId;
        }

        public void setModelId(String modelId) {
            this.modelId = modelId;
        }

        public String getBaseUrl() {
            return baseUrl == null || baseUrl.isBlank()
                    ? "https://api.deepinfra.com/v1/openai"
                    : baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public int getTimeoutSeconds() {
            if (timeoutSeconds < 1) {
                return 20;
            }
            if (timeoutSeconds > 120) {
                return 120;
            }
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public boolean isConfigured() {
            return enabled && !getApiKey().isBlank() && !getModelId().isBlank();
        }
    }

    public static class Qr {
        private int sizePx = 320;
        private int batchMaxCount = 200;

        public int getSizePx() {
            if (sizePx < 128) {
                return 128;
            }
            if (sizePx > 1024) {
                return 1024;
            }
            return sizePx;
        }

        public void setSizePx(int sizePx) {
            this.sizePx = sizePx;
        }

        public int getBatchMaxCount() {
            if (batchMaxCount < 1) {
                return 1;
            }
            if (batchMaxCount > 1000) {
                return 1000;
            }
            return batchMaxCount;
        }

        public void setBatchMaxCount(int batchMaxCount) {
            this.batchMaxCount = batchMaxCount;
        }
    }

    public static class Catalog {
        private long maxUploadBytes = 2_097_152;
        private int maxRows = 2000;
        private double zipMinInflateRatio = 0.01d;
        private long zipMaxEntryBytes = 5_242_880;
        private long zipMaxTextSize = 10_485_760;

        public long getMaxUploadBytes() {
            return maxUploadBytes;
        }

        public void setMaxUploadBytes(long maxUploadBytes) {
            this.maxUploadBytes = maxUploadBytes;
        }

        public int getMaxRows() {
            return maxRows;
        }

        public void setMaxRows(int maxRows) {
            this.maxRows = maxRows;
        }

        public double getZipMinInflateRatio() {
            return zipMinInflateRatio;
        }

        public void setZipMinInflateRatio(double zipMinInflateRatio) {
            this.zipMinInflateRatio = zipMinInflateRatio;
        }

        public long getZipMaxEntryBytes() {
            return zipMaxEntryBytes;
        }

        public void setZipMaxEntryBytes(long zipMaxEntryBytes) {
            this.zipMaxEntryBytes = zipMaxEntryBytes;
        }

        public long getZipMaxTextSize() {
            return zipMaxTextSize;
        }

        public void setZipMaxTextSize(long zipMaxTextSize) {
            this.zipMaxTextSize = zipMaxTextSize;
        }
    }

    public static class Monitor {
        private int defaultWindowHours = 12;
        private int maxWindowDays = 93;
        private int recentFeedLimit = 50;

        public int getDefaultWindowHours() {
            return defaultWindowHours < 1 ? 12 : defaultWindowHours;
        }

        public void setDefaultWindowHours(int defaultWindowHours) {
            this.defaultWindowHours = defaultWindowHours;
        }

        public int getMaxWindowDays() {
            return maxWindowDays < 1 ? 93 : maxWindowDays;
        }

        public void setMaxWindowDays(int maxWindowDays) {
            this.maxWindowDays = maxWindowDays;
        }

        public int getRecentFeedLimit() {
            if (recentFeedLimit < 1) {
                return 50;
            }
            if (recentFeedLimit > 100) {
                return 100;
            }
            return recentFeedLimit;
        }

        public void setRecentFeedLimit(int recentFeedLimit) {
            this.recentFeedLimit = recentFeedLimit;
        }
    }

    public static class Timeline {
        private int defaultWindowHours = 12;
        private int maxWindowDays = 31;
        private int defaultPageSize = 50;
        private int maxPageSize = 100;
        private int maxMergeDepth = 2000;

        public int getDefaultWindowHours() {
            return defaultWindowHours < 1 ? 12 : defaultWindowHours;
        }

        public void setDefaultWindowHours(int defaultWindowHours) {
            this.defaultWindowHours = defaultWindowHours;
        }

        public int getMaxWindowDays() {
            return maxWindowDays < 1 ? 31 : maxWindowDays;
        }

        public void setMaxWindowDays(int maxWindowDays) {
            this.maxWindowDays = maxWindowDays;
        }

        public int getDefaultPageSize() {
            return defaultPageSize < 1 ? 50 : Math.min(defaultPageSize, maxPageSize);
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

        public int getMaxMergeDepth() {
            return maxMergeDepth < 1 ? 2000 : maxMergeDepth;
        }

        public void setMaxMergeDepth(int maxMergeDepth) {
            this.maxMergeDepth = maxMergeDepth;
        }
    }

    public static class Export {
        private int defaultWindowHours = 12;
        private int maxWindowDays = 93;
        private int pageSize = 500;

        public int getDefaultWindowHours() {
            return defaultWindowHours < 1 ? 12 : defaultWindowHours;
        }

        public void setDefaultWindowHours(int defaultWindowHours) {
            this.defaultWindowHours = defaultWindowHours;
        }

        public int getMaxWindowDays() {
            return maxWindowDays < 1 ? 93 : maxWindowDays;
        }

        public void setMaxWindowDays(int maxWindowDays) {
            this.maxWindowDays = maxWindowDays;
        }

        public int getPageSize() {
            if (pageSize < 1) {
                return 500;
            }
            if (pageSize > 2000) {
                return 2000;
            }
            return pageSize;
        }

        public void setPageSize(int pageSize) {
            this.pageSize = pageSize;
        }
    }

    public static class Readings {
        private int maxAdhocPerSubmission = 20;

        public int getMaxAdhocPerSubmission() {
            if (maxAdhocPerSubmission < 1) {
                return 20;
            }
            if (maxAdhocPerSubmission > 20) {
                return 20;
            }
            return maxAdhocPerSubmission;
        }

        public void setMaxAdhocPerSubmission(int maxAdhocPerSubmission) {
            this.maxAdhocPerSubmission = maxAdhocPerSubmission;
        }
    }
}
package com.factory.central.report;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.report")
public class ReportProperties {

    private int defaultWindowHours = 8;
    private int maxWindowDays = 93;
    private long maxLogoBytes = 2_097_152L;
    private int manualRowCap = 10_000;
    private int maxColumns = 64;
    private int telemetryQueryTimeoutMs = 15_000;
    private final ObjectStorage objectStorage = new ObjectStorage();

    public int getDefaultWindowHours() {
        return defaultWindowHours;
    }

    public void setDefaultWindowHours(int defaultWindowHours) {
        this.defaultWindowHours = defaultWindowHours;
    }

    public int getMaxWindowDays() {
        return maxWindowDays;
    }

    public void setMaxWindowDays(int maxWindowDays) {
        this.maxWindowDays = maxWindowDays;
    }

    public long getMaxLogoBytes() {
        return maxLogoBytes;
    }

    public void setMaxLogoBytes(long maxLogoBytes) {
        this.maxLogoBytes = maxLogoBytes;
    }

    public int getManualRowCap() {
        return manualRowCap;
    }

    public void setManualRowCap(int manualRowCap) {
        this.manualRowCap = manualRowCap;
    }

    public int getMaxColumns() {
        return maxColumns;
    }

    public void setMaxColumns(int maxColumns) {
        this.maxColumns = maxColumns;
    }

    public int getTelemetryQueryTimeoutMs() {
        return telemetryQueryTimeoutMs;
    }

    public void setTelemetryQueryTimeoutMs(int telemetryQueryTimeoutMs) {
        this.telemetryQueryTimeoutMs = telemetryQueryTimeoutMs;
    }

    public ObjectStorage getObjectStorage() {
        return objectStorage;
    }

    public static class ObjectStorage {
        private String endpoint = "";
        private String bucket = "";
        private String accessKey = "";
        private String secretKey = "";
        private String region = "us-east-1";
        private boolean pathStyle = true;
        private int connectTimeoutMs = 3000;
        private int socketTimeoutMs = 10_000;
        private int callTimeoutMs = 15_000;

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getBucket() {
            return bucket;
        }

        public void setBucket(String bucket) {
            this.bucket = bucket;
        }

        public String getAccessKey() {
            return accessKey;
        }

        public void setAccessKey(String accessKey) {
            this.accessKey = accessKey;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }

        public String getRegion() {
            return region;
        }

        public void setRegion(String region) {
            this.region = region;
        }

        public boolean isPathStyle() {
            return pathStyle;
        }

        public void setPathStyle(boolean pathStyle) {
            this.pathStyle = pathStyle;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getSocketTimeoutMs() {
            return socketTimeoutMs;
        }

        public void setSocketTimeoutMs(int socketTimeoutMs) {
            this.socketTimeoutMs = socketTimeoutMs;
        }

        public int getCallTimeoutMs() {
            return callTimeoutMs;
        }

        public void setCallTimeoutMs(int callTimeoutMs) {
            this.callTimeoutMs = callTimeoutMs;
        }
    }
}
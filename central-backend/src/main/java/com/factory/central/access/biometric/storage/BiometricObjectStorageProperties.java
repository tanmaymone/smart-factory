package com.factory.central.access.biometric.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.auth.biometric-object")
public class BiometricObjectStorageProperties {

    private String endpoint = "http://127.0.0.1:9000";
    private String bucket = "smart-factory-logbook";
    private String accessKey = "minioadmin";
    private String secretKey = "minioadmin-dev";
    private String region = "us-east-1";
    private boolean pathStyle = true;
    private long connectTimeoutMs = 3000;
    private long socketTimeoutMs = 10000;
    private long callTimeoutMs = 15000;

    public String getEndpoint() {
        return endpoint == null ? "" : endpoint.trim();
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getBucket() {
        return bucket == null ? "" : bucket.trim();
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getAccessKey() {
        return accessKey == null ? "" : accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey == null ? "" : secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getRegion() {
        return region == null || region.isBlank() ? "us-east-1" : region.trim();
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

    public long getConnectTimeoutMs() {
        return connectTimeoutMs < 500 ? 500 : connectTimeoutMs;
    }

    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public long getSocketTimeoutMs() {
        return socketTimeoutMs < 1000 ? 1000 : socketTimeoutMs;
    }

    public void setSocketTimeoutMs(long socketTimeoutMs) {
        this.socketTimeoutMs = socketTimeoutMs;
    }

    public long getCallTimeoutMs() {
        return callTimeoutMs < 1000 ? 1000 : callTimeoutMs;
    }

    public void setCallTimeoutMs(long callTimeoutMs) {
        this.callTimeoutMs = callTimeoutMs;
    }
}
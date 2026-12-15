package com.factory.central.hmi;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.hmi")
public class HmiProperties {

    private int maxElements = 200;
    private int maxRulesPerElement = 8;
    private int minCanvas = 64;
    private int maxCanvas = 4096;
    private int maxScreensPerLine = 32;
    private long maxBackgroundBytes = 10_485_760L;
    private ObjectStorage objectStorage = new ObjectStorage();

    public int getMaxElements() {
        return maxElements;
    }

    public void setMaxElements(int maxElements) {
        this.maxElements = maxElements;
    }

    public int getMaxRulesPerElement() {
        return maxRulesPerElement;
    }

    public void setMaxRulesPerElement(int maxRulesPerElement) {
        this.maxRulesPerElement = maxRulesPerElement;
    }

    public int getMinCanvas() {
        return minCanvas;
    }

    public void setMinCanvas(int minCanvas) {
        this.minCanvas = minCanvas;
    }

    public int getMaxCanvas() {
        return maxCanvas;
    }

    public void setMaxCanvas(int maxCanvas) {
        this.maxCanvas = maxCanvas;
    }

    public int getMaxScreensPerLine() {
        return maxScreensPerLine;
    }

    public void setMaxScreensPerLine(int maxScreensPerLine) {
        this.maxScreensPerLine = maxScreensPerLine;
    }

    public long getMaxBackgroundBytes() {
        return maxBackgroundBytes;
    }

    public void setMaxBackgroundBytes(long maxBackgroundBytes) {
        this.maxBackgroundBytes = maxBackgroundBytes;
    }

    public ObjectStorage getObjectStorage() {
        return objectStorage;
    }

    public void setObjectStorage(ObjectStorage objectStorage) {
        this.objectStorage = objectStorage;
    }

    public static class ObjectStorage {
        private String endpoint = "http://127.0.0.1:9000";
        private String bucket = "smart-factory-logbook";
        private String accessKey = "minioadmin";
        private String secretKey = "minioadmin-dev";
        private String region = "us-east-1";
        private boolean pathStyle = true;
        private long connectTimeoutMs = 3000;
        private long socketTimeoutMs = 10_000;
        private long callTimeoutMs = 15_000;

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

        public long getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(long connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public long getSocketTimeoutMs() {
            return socketTimeoutMs;
        }

        public void setSocketTimeoutMs(long socketTimeoutMs) {
            this.socketTimeoutMs = socketTimeoutMs;
        }

        public long getCallTimeoutMs() {
            return callTimeoutMs;
        }

        public void setCallTimeoutMs(long callTimeoutMs) {
            this.callTimeoutMs = callTimeoutMs;
        }
    }
}
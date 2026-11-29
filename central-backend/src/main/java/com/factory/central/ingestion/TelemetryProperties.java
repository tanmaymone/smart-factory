package com.factory.central.ingestion;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.telemetry")
public class TelemetryProperties {

    private int batchSize = 200;
    private long flushIntervalMs = 500;
    private int queueCapacity = 2000;
    private double saturationWarnRatio = 0.8;

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public long getFlushIntervalMs() {
        return flushIntervalMs;
    }

    public void setFlushIntervalMs(long flushIntervalMs) {
        this.flushIntervalMs = flushIntervalMs;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public double getSaturationWarnRatio() {
        return saturationWarnRatio;
    }

    public void setSaturationWarnRatio(double saturationWarnRatio) {
        this.saturationWarnRatio = saturationWarnRatio;
    }
}

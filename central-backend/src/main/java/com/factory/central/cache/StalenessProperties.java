package com.factory.central.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.staleness")
public class StalenessProperties {

    private long edgeHeartbeatStaleMs = 30_000;
    private long tagStaleMs = 60_000;
    private long sweepIntervalMs = 5_000;

    public long getEdgeHeartbeatStaleMs() {
        return edgeHeartbeatStaleMs;
    }

    public void setEdgeHeartbeatStaleMs(long edgeHeartbeatStaleMs) {
        this.edgeHeartbeatStaleMs = edgeHeartbeatStaleMs;
    }

    public long getTagStaleMs() {
        return tagStaleMs;
    }

    public void setTagStaleMs(long tagStaleMs) {
        this.tagStaleMs = tagStaleMs;
    }

    public long getSweepIntervalMs() {
        return sweepIntervalMs;
    }

    public void setSweepIntervalMs(long sweepIntervalMs) {
        this.sweepIntervalMs = sweepIntervalMs;
    }
}
package com.factory.central.exportgate;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.history")
public record HistoryGateProperties(int maxConcurrent, long acquireTimeoutMs) {

    public HistoryGateProperties {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("app.history.max-concurrent must be >= 1");
        }
        if (acquireTimeoutMs < 0) {
            throw new IllegalArgumentException("app.history.acquire-timeout-ms must be >= 0");
        }
    }
}
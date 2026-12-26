package com.factory.central.exportgate;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.export")
public record ExportGateProperties(int maxConcurrent, long acquireTimeoutMs) {

    public ExportGateProperties {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("app.export.max-concurrent must be >= 1");
        }
        if (acquireTimeoutMs < 0) {
            throw new IllegalArgumentException("app.export.acquire-timeout-ms must be >= 0");
        }
    }
}
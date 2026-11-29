package com.factory.edge.mqtt;

import java.time.Instant;

/** Local MQTT link health for edge diagnostics (not the Section 7.4 heartbeat topic). */
public record EdgeLinkHealth(
        String status,
        int bufferedCount,
        int maxCapacity,
        double utilizationPercent,
        long droppedCount,
        Instant lastDroppedAt,
        Instant lastPublishAt,
        String lastError) {

    public static final String CONNECTED = "CONNECTED";
    public static final String DISCONNECTED = "DISCONNECTED";

    public EdgeLinkHealth(String status, int bufferedCount, Instant lastPublishAt) {
        this(status, bufferedCount, 0, 0.0, 0L, null, lastPublishAt, null);
    }

    public EdgeLinkHealth(String status, int bufferedCount, Instant lastPublishAt, String lastError) {
        this(status, bufferedCount, 0, 0.0, 0L, null, lastPublishAt, lastError);
    }
}
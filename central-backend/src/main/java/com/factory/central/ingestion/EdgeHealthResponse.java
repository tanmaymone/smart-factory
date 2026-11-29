package com.factory.central.ingestion;

import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import java.time.Instant;

public record EdgeHealthResponse(
        String siteId,
        EdgeHealthStatus status,
        boolean stale,
        String phase,
        boolean plcConnected,
        Long appliedVersion,
        String activeProtocol,
        String endpointUrl,
        int bufferedMessagesCount,
        Integer bufferMaxCapacity,
        Double bufferUtilizationPercent,
        long bufferDroppedCount,
        Instant bufferLastDroppedAt,
        Instant timestamp,
        Instant lastReceivedAt,
        Long heartbeatAgeMs) {

    public static EdgeHealthResponse from(EdgeHealthView view) {
        return new EdgeHealthResponse(
                view.siteId(),
                view.status(),
                view.stale(),
                view.phase(),
                view.plcConnected(),
                view.appliedVersion(),
                view.activeProtocol(),
                view.endpointUrl(),
                view.bufferedMessagesCount(),
                view.bufferMaxCapacity(),
                view.bufferUtilizationPercent(),
                view.bufferDroppedCount(),
                view.bufferLastDroppedAt(),
                view.timestamp(),
                view.lastReceivedAt(),
                view.heartbeatAgeMs());
    }
}
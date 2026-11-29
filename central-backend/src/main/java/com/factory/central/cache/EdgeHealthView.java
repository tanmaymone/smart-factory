package com.factory.central.cache;

import java.time.Instant;

public record EdgeHealthView(
        String siteId,
        EdgeHealthStatus status,
        boolean stale,
        String phase,
        boolean plcConnected,
        Long appliedVersion,
        String activeProtocol,
        String endpointUrl,
        int bufferedMessagesCount,
        Instant timestamp,
        Instant lastReceivedAt,
        Long heartbeatAgeMs) {}
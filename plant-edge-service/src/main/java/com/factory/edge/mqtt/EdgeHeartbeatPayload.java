package com.factory.edge.mqtt;

import java.time.Instant;

/** Section 7.4 edge heartbeat MQTT payload (no OPC UA secrets or PKI paths). */
public record EdgeHeartbeatPayload(
        String siteId,
        Instant timestamp,
        boolean plcConnected,
        String phase,
        Long appliedVersion,
        String activeProtocol,
        String endpointUrl,
        int bufferedMessagesCount,
        int bufferMaxCapacity,
        double bufferUtilizationPercent,
        long bufferDroppedCount,
        Instant bufferLastDroppedAt) {}
package com.factory.central.cache;

import java.time.Instant;

/** Raw edge heartbeat as last received by central. */
public record EdgeHealthState(
        String siteId,
        Instant timestamp,
        Instant receivedAt,
        boolean plcConnected,
        String phase,
        Long appliedVersion,
        String activeProtocol,
        String endpointUrl,
        int bufferedMessagesCount) {}
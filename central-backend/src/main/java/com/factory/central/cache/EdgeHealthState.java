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
        int bufferedMessagesCount,
        Integer bufferMaxCapacity,
        Double bufferUtilizationPercent,
        long bufferDroppedCount,
        Instant bufferLastDroppedAt) {

    public EdgeHealthState(
            String siteId,
            Instant timestamp,
            Instant receivedAt,
            boolean plcConnected,
            String phase,
            Long appliedVersion,
            String activeProtocol,
            String endpointUrl,
            int bufferedMessagesCount) {
        this(
                siteId,
                timestamp,
                receivedAt,
                plcConnected,
                phase,
                appliedVersion,
                activeProtocol,
                endpointUrl,
                bufferedMessagesCount,
                null,
                null,
                0L,
                null);
    }
}
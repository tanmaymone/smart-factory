package com.factory.central.cache;

import com.factory.central.cache.TagFreshness.StaleReason;
import java.time.Duration;
import java.time.Instant;

/** Option A+ staleness: edge heartbeat drives tag stale; tag-age fallback when UNKNOWN. */
public final class EdgeHealthEvaluator {

    private EdgeHealthEvaluator() {}

    public static EdgeHealthView evaluateSite(EdgeHealthState state, Instant now, StalenessProperties props) {
        if (state == null) {
            return unknownView(null, now);
        }
        long heartbeatAgeMs = Math.max(0L, Duration.between(state.receivedAt(), now).toMillis());
        EdgeHealthStatus status = deriveStatus(state, heartbeatAgeMs, props.getEdgeHeartbeatStaleMs());
        boolean stale =
                status == EdgeHealthStatus.OFFLINE
                        || status == EdgeHealthStatus.BACKOFF
                        || status == EdgeHealthStatus.SECURITY_REJECTED;
        return new EdgeHealthView(
                state.siteId(),
                status,
                stale,
                state.phase(),
                state.plcConnected(),
                state.appliedVersion(),
                state.activeProtocol(),
                state.endpointUrl(),
                state.bufferedMessagesCount(),
                state.bufferMaxCapacity(),
                state.bufferUtilizationPercent(),
                state.bufferDroppedCount(),
                state.bufferLastDroppedAt(),
                state.timestamp(),
                state.receivedAt(),
                heartbeatAgeMs);
    }

    public static EdgeHealthView unknownView(String siteId, Instant now) {
        return new EdgeHealthView(
                siteId,
                EdgeHealthStatus.UNKNOWN,
                false,
                null,
                false,
                null,
                null,
                null,
                0,
                null,
                null,
                0L,
                null,
                null,
                null,
                null);
    }

    public static TagFreshness evaluateTag(
            LatestTagState tag, EdgeHealthView siteHealth, Instant now, StalenessProperties props) {
        Long ageMs = tagAgeMs(tag.timestamp(), now);
        if (siteHealth == null || siteHealth.status() == EdgeHealthStatus.UNKNOWN) {
            boolean expired = ageMs != null && ageMs > props.getTagStaleMs();
            return new TagFreshness(ageMs, expired, expired ? StaleReason.TAG_EXPIRED : null);
        }
        return switch (siteHealth.status()) {
            case OFFLINE -> new TagFreshness(ageMs, true, StaleReason.EDGE_OFFLINE);
            case SECURITY_REJECTED -> new TagFreshness(ageMs, true, StaleReason.EDGE_SECURITY_REJECTED);
            case BACKOFF -> new TagFreshness(ageMs, true, StaleReason.EDGE_BACKOFF);
            case ONLINE, IDLE -> new TagFreshness(ageMs, false, null);
            case UNKNOWN -> {
                boolean expired = ageMs != null && ageMs > props.getTagStaleMs();
                yield new TagFreshness(ageMs, expired, expired ? StaleReason.TAG_EXPIRED : null);
            }
        };
    }

    private static EdgeHealthStatus deriveStatus(EdgeHealthState state, long heartbeatAgeMs, long staleMs) {
        if (heartbeatAgeMs > staleMs) {
            return EdgeHealthStatus.OFFLINE;
        }
        String phase = state.phase() == null ? "" : state.phase().trim().toUpperCase();
        if ("IDLE".equals(phase)) {
            return EdgeHealthStatus.IDLE;
        }
        if ("SECURITY_REJECTED".equals(phase)) {
            return EdgeHealthStatus.SECURITY_REJECTED;
        }
        if ("BACKOFF".equals(phase)
                || "STOPPED".equals(phase)
                || "STARTING".equals(phase)
                || !state.plcConnected()) {
            return EdgeHealthStatus.BACKOFF;
        }
        if ("UP".equals(phase) && state.plcConnected()) {
            return EdgeHealthStatus.ONLINE;
        }
        return EdgeHealthStatus.BACKOFF;
    }

    private static Long tagAgeMs(Instant timestamp, Instant now) {
        if (timestamp == null) {
            return null;
        }
        return Math.max(0L, Duration.between(timestamp, now).toMillis());
    }
}
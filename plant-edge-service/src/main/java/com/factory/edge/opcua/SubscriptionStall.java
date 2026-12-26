package com.factory.edge.opcua;

import java.time.Duration;
import java.time.Instant;

/**
 * A session can stay UP after the server drops the subscription. Silence alone is not a stall:
 * deadband and steady values produce no notifications. A stall is silence plus a Read whose value
 * moved.
 */
final class SubscriptionStall {

    static final long SILENCE_MS = 12_000L;
    static final long CHECK_INTERVAL_MS = 10_000L;

    private SubscriptionStall() {}

    static boolean silent(Instant lastReceivedAt, Instant now) {
        if (now == null) {
            return false;
        }
        if (lastReceivedAt == null) {
            return true;
        }
        return Duration.between(lastReceivedAt, now).toMillis() >= SILENCE_MS;
    }

    static boolean missedUpdate(Object lastValue, Object serverValue) {
        if (serverValue == null) {
            return false;
        }
        if (lastValue == null) {
            return true;
        }
        if (lastValue instanceof Number last && serverValue instanceof Number server) {
            // Float samples round-trip through Double; ignore binary noise, not a real change.
            return Math.abs(last.doubleValue() - server.doubleValue()) > 1e-4;
        }
        if (lastValue instanceof Boolean || serverValue instanceof Boolean) {
            return !lastValue.equals(serverValue);
        }
        return !lastValue.equals(serverValue);
    }
}

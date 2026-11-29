package com.factory.edge.buffer;

import java.time.Instant;

public record BufferStats(
        int bufferedCount,
        int maxCapacity,
        double utilizationPercent,
        long droppedCount,
        Instant lastDroppedAt) {

    public static BufferStats of(int bufferedCount, int maxCapacity, long droppedCount, Instant lastDroppedAt) {
        int cap = Math.max(1, maxCapacity);
        double pct = Math.min(100.0, Math.round((bufferedCount * 1000.0) / cap) / 10.0);
        return new BufferStats(Math.max(0, bufferedCount), cap, pct, Math.max(0L, droppedCount), lastDroppedAt);
    }
}
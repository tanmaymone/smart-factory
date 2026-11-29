package com.factory.central.ingestion;

public record IngestQueueStats(
        int queueDepth,
        int inFlightCount,
        int queueCapacity,
        double utilizationPercent,
        long totalRowsWritten,
        long totalDroppedRows,
        long totalSaturationEvents,
        long totalWriteFailures) {}
package com.factory.central.stream;

import java.time.Instant;

public record CriticalWriteUpdateEvent(
        String approvalRequestId,
        String siteId,
        String lineId,
        String tagCode,
        String status,
        String requestedValue,
        String requestedBy,
        String reviewedBy,
        String commandId,
        String rejectionReason,
        Instant occurredAt) {}
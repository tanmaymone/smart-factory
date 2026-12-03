package com.factory.central.command;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Narrow read-only export for shift timeline command audit rows. */
public interface CommandAuditReadPort {

    long countInWindow(String siteId, String lineId, Instant from, Instant to);

    List<CommandAuditTimelineEntry> findInWindow(String siteId, String lineId, Instant from, Instant to, int limit);

    record CommandAuditTimelineEntry(
            UUID commandId,
            String siteId,
            String lineId,
            String tagCode,
            String requestedValue,
            String previousValue,
            String appliedValue,
            String requestedBy,
            String reason,
            String status,
            String rejectionReason,
            Instant createdAt,
            Instant ackedAt) {}
}
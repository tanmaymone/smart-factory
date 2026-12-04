package com.factory.central.command.read;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BatchCommandInterventionPort {

    List<CommandInterventionRow> findInWindow(
            String siteId, String lineId, UUID batchRunId, Instant from, Instant toInclusive);

    record CommandInterventionRow(
            UUID commandId,
            String siteId,
            String lineId,
            String tagCode,
            String requestedValue,
            String previousValue,
            String appliedValue,
            String status,
            String originType,
            Instant createdAt) {}
}
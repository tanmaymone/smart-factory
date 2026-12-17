package com.factory.central.command.read;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ShiftCommandAuditReadPort {

    ShiftCommandWindowSummary summarizeWindow(String siteId, String lineId, Instant from, Instant toExclusive, int maxFailures);

    record ShiftCommandWindowSummary(
            long total,
            Map<String, Long> byStatus,
            Map<String, Long> byOriginType,
            List<CommandFailureSample> failures) {}

    record CommandFailureSample(
            UUID commandId,
            String tagCode,
            String status,
            String originType,
            UUID batchRunId,
            UUID recipeRuleId,
            UUID proposalId,
            UUID aiSuggestionId,
            Instant createdAt) {}
}
package com.factory.central.stream;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record BatchStreamEvent(
        String eventType,
        String siteId,
        String lineId,
        UUID batchRunId,
        Instant capturedAt,
        List<SignalSummary> signals,
        RuleAlertPayload ruleAlert,
        ProposalPayload proposal,
        AutoCommandPayload autoCommand,
        CircuitBreakerPayload circuitBreaker,
        SuggestionPayload suggestion) {

    public static BatchStreamEvent signalUpdate(
            String siteId, String lineId, UUID batchRunId, Instant capturedAt, List<SignalSummary> signals) {
        return new BatchStreamEvent(
                EventType.SIGNAL_UPDATE, siteId, lineId, batchRunId, capturedAt, signals, null, null, null, null, null);
    }

    public static BatchStreamEvent ruleAlert(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            RuleAlertPayload payload) {
        return new BatchStreamEvent(
                EventType.RULE_ALERT, siteId, lineId, batchRunId, capturedAt, null, payload, null, null, null, null);
    }

    public static BatchStreamEvent proposalCreated(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            UUID proposalId,
            UUID recipeRuleId,
            String ruleKey,
            String tagCode,
            String proposedValue,
            Instant expiresAt) {
        return new BatchStreamEvent(
                EventType.PROPOSAL_CREATED,
                siteId,
                lineId,
                batchRunId,
                capturedAt,
                null,
                null,
                new ProposalPayload(
                        proposalId, recipeRuleId, ruleKey, tagCode, proposedValue, "PENDING", expiresAt, null, null),
                null,
                null,
                null);
    }

    public static BatchStreamEvent proposalUpdated(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            UUID proposalId,
            UUID recipeRuleId,
            String ruleKey,
            String tagCode,
            String proposedValue,
            String status,
            Instant expiresAt,
            UUID commandId,
            String reviewedBy) {
        return new BatchStreamEvent(
                EventType.PROPOSAL_UPDATED,
                siteId,
                lineId,
                batchRunId,
                capturedAt,
                null,
                null,
                new ProposalPayload(
                        proposalId, recipeRuleId, ruleKey, tagCode, proposedValue, status, expiresAt, commandId, reviewedBy),
                null,
                null,
                null);
    }

    public static BatchStreamEvent autoCommandDispatched(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            AutoCommandPayload payload) {
        return new BatchStreamEvent(
                EventType.AUTO_COMMAND_DISPATCHED, siteId, lineId, batchRunId, capturedAt, null, null, null, payload, null, null);
    }

    public static BatchStreamEvent autoCircuitOpen(
            String siteId, String lineId, UUID batchRunId, Instant capturedAt, CircuitBreakerPayload payload) {
        return new BatchStreamEvent(
                EventType.AUTO_CIRCUIT_OPEN, siteId, lineId, batchRunId, capturedAt, null, null, null, null, payload, null);
    }

    public static BatchStreamEvent suggestionCreated(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            SuggestionPayload payload) {
        return new BatchStreamEvent(
                EventType.SUGGESTION_CREATED, siteId, lineId, batchRunId, capturedAt, null, null, null, null, null, payload);
    }

    public static BatchStreamEvent suggestionUpdated(
            String siteId,
            String lineId,
            UUID batchRunId,
            Instant capturedAt,
            SuggestionPayload payload) {
        return new BatchStreamEvent(
                EventType.SUGGESTION_UPDATED, siteId, lineId, batchRunId, capturedAt, null, null, null, null, null, payload);
    }

    public static final class EventType {
        public static final String SIGNAL_UPDATE = "SIGNAL_UPDATE";
        public static final String RULE_ALERT = "RULE_ALERT";
        public static final String PROPOSAL_CREATED = "PROPOSAL_CREATED";
        public static final String PROPOSAL_UPDATED = "PROPOSAL_UPDATED";
        public static final String AUTO_COMMAND_DISPATCHED = "AUTO_COMMAND_DISPATCHED";
        public static final String AUTO_CIRCUIT_OPEN = "AUTO_CIRCUIT_OPEN";
        public static final String SUGGESTION_CREATED = "SUGGESTION_CREATED";
        public static final String SUGGESTION_UPDATED = "SUGGESTION_UPDATED";

        private EventType() {}
    }

  public record SignalSummary(
            String tagCode,
            String status,
            Double filteredValue,
            Double d1Value,
            Double d2Value,
            Double r2,
            int sampleCount,
            int windowSec,
            boolean valid,
            String resetReason) {}

    public record RuleAlertPayload(
            UUID recipeRuleId,
            String ruleKey,
            UUID phaseId,
            String severity,
            String message,
            Map<String, Object> inputVector) {}

    public record ProposalPayload(
            UUID proposalId,
            UUID recipeRuleId,
            String ruleKey,
            String tagCode,
            String proposedValue,
            String status,
            Instant expiresAt,
            UUID commandId,
            String reviewedBy) {}

    public record AutoCommandPayload(
            UUID recipeRuleId,
            String ruleKey,
            UUID commandId,
            String tagCode,
            String targetValue,
            String commandStatus) {}

    public record CircuitBreakerPayload(
            UUID recipeRuleId,
            String ruleKey,
            UUID lastCommandId,
            int consecutiveFailures,
            int threshold,
            String reason) {}

    public record SuggestionPayload(
            UUID suggestionId,
            UUID phaseId,
            String triggerType,
            String guardrailStatus,
            String status,
            Instant expiresAt,
            UUID commandId,
            String reviewedBy,
            String dismissalReason) {}
}
package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public class CommandAuditLog {

    private UUID commandId;
    private String siteId;
    private String lineId;
    private String tagCode;
    private String requestedValue;
    private String previousValue;
    private String requestedBy;
    private String reason;
    private CommandStatus status;
    private String rejectionReason;
    private String appliedValue;
    private Instant createdAt;
    private Instant ackedAt;
    private CommandOriginType originType = CommandOriginType.OPERATOR;
    private UUID batchRunId;
    private UUID recipeRuleId;
    private UUID proposalId;
    private UUID aiSuggestionId;
    private UUID recipeId;
    private UUID recipeVersionId;

    protected CommandAuditLog() {}

    public CommandAuditLog(
            UUID commandId,
            String siteId,
            String lineId,
            String tagCode,
            String requestedValue,
            String previousValue,
            String requestedBy,
            String reason,
            CommandStatus status,
            String rejectionReason,
            Instant createdAt) {
        this(commandId, siteId, lineId, tagCode, requestedValue, previousValue, requestedBy, reason, status, rejectionReason, createdAt, CommandProvenance.operator());
    }

    public CommandAuditLog(
            UUID commandId,
            String siteId,
            String lineId,
            String tagCode,
            String requestedValue,
            String previousValue,
            String requestedBy,
            String reason,
            CommandStatus status,
            String rejectionReason,
            Instant createdAt,
            CommandProvenance provenance) {
        this.commandId = commandId;
        this.siteId = siteId;
        this.lineId = lineId;
        this.tagCode = tagCode;
        this.requestedValue = requestedValue;
        this.previousValue = previousValue;
        this.requestedBy = requestedBy;
        this.reason = reason;
        this.status = status;
        this.rejectionReason = rejectionReason;
        this.createdAt = createdAt;
        CommandProvenance p = provenance == null ? CommandProvenance.operator() : provenance;
        this.originType = p.originType();
        this.batchRunId = p.batchRunId();
        this.recipeRuleId = p.recipeRuleId();
        this.proposalId = p.proposalId();
        this.aiSuggestionId = p.aiSuggestionId();
        this.recipeId = p.recipeId();
        this.recipeVersionId = p.recipeVersionId();
    }

    public UUID getCommandId() {
        return commandId;
    }

    public String getSiteId() {
        return siteId;
    }

    public String getLineId() {
        return lineId;
    }

    public String getTagCode() {
        return tagCode;
    }

    public String getRequestedValue() {
        return requestedValue;
    }

    public String getPreviousValue() {
        return previousValue;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public String getReason() {
        return reason;
    }

    public CommandStatus getStatus() {
        return status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public String getAppliedValue() {
        return appliedValue;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getAckedAt() {
        return ackedAt;
    }

    public CommandOriginType getOriginType() {
        return originType;
    }

    public UUID getBatchRunId() {
        return batchRunId;
    }

    public UUID getRecipeRuleId() {
        return recipeRuleId;
    }

    public UUID getProposalId() {
        return proposalId;
    }

    public UUID getAiSuggestionId() {
        return aiSuggestionId;
    }

    public UUID getRecipeId() {
        return recipeId;
    }

    public UUID getRecipeVersionId() {
        return recipeVersionId;
    }

    void attachTerminalFields(String appliedValue, Instant ackedAt) {
        this.appliedValue = appliedValue;
        this.ackedAt = ackedAt;
    }
}

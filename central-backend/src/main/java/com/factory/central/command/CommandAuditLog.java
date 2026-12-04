package com.factory.central.command;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "command_audit_logs")
public class CommandAuditLog {

    @Id
    @Column(name = "command_id", nullable = false)
    private UUID commandId;

    @Column(name = "site_id", nullable = false, length = 64)
    private String siteId;

    @Column(name = "line_id", nullable = false, length = 64)
    private String lineId;

    @Column(name = "tag_code", nullable = false, length = 128)
    private String tagCode;

    @Column(name = "requested_value", nullable = false, length = 255)
    private String requestedValue;

    @Column(name = "previous_value", length = 255)
    private String previousValue;

    @Column(name = "requested_by", nullable = false, length = 255)
    private String requestedBy;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CommandStatus status;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "applied_value", length = 255)
    private String appliedValue;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "acked_at")
    private Instant ackedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin_type", nullable = false, length = 32)
    private CommandOriginType originType = CommandOriginType.OPERATOR;

    @Column(name = "batch_run_id")
    private UUID batchRunId;

    @Column(name = "recipe_rule_id")
    private UUID recipeRuleId;

    @Column(name = "proposal_id")
    private UUID proposalId;

    @Column(name = "ai_suggestion_id")
    private UUID aiSuggestionId;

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
}

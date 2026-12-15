package com.factory.central.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.access.ActorContext;
import com.factory.central.command.CriticalWriteDtos.CriticalWritePage;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteRejectRequest;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteRejectResponse;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteSummary;
import com.factory.central.command.ai.CommandAiSuggestionHook;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CriticalWriteService {

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final CriticalWriteJdbcRepository repository;
    private final TagMappingRepository tagMappingRepository;
    private final CommandService commandService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Optional<CommandProposalHook> proposalHook;
    private final Optional<CommandAiSuggestionHook> aiSuggestionHook;
    private final TransactionTemplate transactionTemplate;

    public CriticalWriteService(
            CriticalWriteJdbcRepository repository,
            TagMappingRepository tagMappingRepository,
            CommandService commandService,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<CommandProposalHook> proposalHook,
            ObjectProvider<CommandAiSuggestionHook> aiSuggestionHook,
            TransactionTemplate transactionTemplate) {
        this.repository = repository;
        this.tagMappingRepository = tagMappingRepository;
        this.commandService = commandService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.proposalHook = Optional.ofNullable(proposalHook.getIfAvailable());
        this.aiSuggestionHook = Optional.ofNullable(aiSuggestionHook.getIfAvailable());
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public CriticalWritePage list(
            String siteId,
            String lineId,
            String tagCode,
            String statusRaw,
            String requestedBy,
            Integer page,
            Integer size) {
        CriticalWriteStatus status = parseStatus(statusRaw);
        String pattern = requestedByPattern(requestedBy);
        int pageIndex = page == null || page < 0 ? 0 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        long total = repository.countFiltered(siteId, lineId, tagCode, status, pattern);
        List<CriticalWriteSummary> items = repository
                .findFiltered(siteId, lineId, tagCode, status, pattern, pageSize, pageIndex * pageSize)
                .stream()
                .map(this::toSummary)
                .toList();
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        return new CriticalWritePage(items, pageIndex, pageSize, total, totalPages);
    }

    @Transactional(readOnly = true)
    public CriticalWriteSummary get(UUID id) {
        return toSummary(requireRow(id));
    }

    public CommandAcceptedResponse approve(ActorContext actor, UUID id) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        CriticalWriteRow row = requirePending(id, now);
        String approver = requireActorId(actor);
        assertNotSelfReview(row.requestedBy(), approver);
        TagMapping tag = requireTag(row);
        CommandProvenance provenance = provenanceFrom(row);
        CommandRequest request = toCommandRequest(row, targetJson(tag, row.requestedValue()));

        try {
            runProposalAiInspect(row, tag, now);
        } catch (CommandException ex) {
            finalizeValidationRejection(row, approver, now, provenance, ex.getMessage());
            throw ex;
        }

        CommandService.GovernedResult evaluation =
                commandService.evaluateGoverned(request, row.requestedBy(), now, provenance);

        if (!evaluation.success()) {
            CommandException failure = evaluation.exception();
            CommandStatus auditStatus = evaluation.status();
            finalizeGovernedRejection(row, approver, now, provenance, auditStatus, failure.getMessage());
            throw failure;
        }

        CommandAuditLog audit;
        try {
            audit = transactionTemplate.execute(
                    status -> commitApproved(row, approver, now, evaluation));
        } catch (ApprovalNotPendingException ex) {
            requirePending(id, now);
            throw notPending();
        } catch (CommandException ex) {
            throw ex;
        }
        if (audit == null) {
            throw notPending();
        }

        CriticalWriteRow approved = requireRow(id);
        commandService.publishCriticalWriteEvent(approved, CriticalWriteStatus.APPROVED, now);

        commandService.publishDispatchedCommand(
                audit, tag, row.requestedValue(), row.requestedBy(), now);

        return new CommandAcceptedResponse(
                audit.getCommandId(), CommandStatus.VALIDATED_DISPATCHED.asString(), id);
    }

    public CriticalWriteRejectResponse reject(ActorContext actor, UUID id, CriticalWriteRejectRequest body) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        String reason = body == null ? null : body.reason();
        if (reason == null || reason.isBlank()) {
            throw new CommandException(
                    CommandErrorCode.APPROVAL_REASON_REQUIRED,
                    "Rejection reason is required",
                    HttpStatus.BAD_REQUEST,
                    null,
                    List.of(new CommandErrorResponse.FieldErrorDetail("reason", "must not be blank")));
        }
        if (reason.length() > 2000) {
            throw new CommandException(
                    CommandErrorCode.VALIDATION_FAILED, "Request validation failed", HttpStatus.BAD_REQUEST);
        }
        CriticalWriteRow row = requirePending(id, now);
        String approver = requireActorId(actor);
        assertNotSelfReview(row.requestedBy(), approver);

        int updated = repository.casHumanRejected(id, approver, now, reason.trim(), now);
        if (updated != 1) {
            requirePending(id, now);
            throw notPending();
        }
        CriticalWriteRow rejected = requireRow(id);
        commandService.publishCriticalWriteEvent(rejected, CriticalWriteStatus.REJECTED, now);
        return new CriticalWriteRejectResponse(id, CriticalWriteStatus.REJECTED.asString(), reason.trim());
    }

    void sweepExpired(Instant now) {
        for (CriticalWriteRow row : repository.sweepExpired(now, 100)) {
            commandService.publishCriticalWriteEvent(row, CriticalWriteStatus.EXPIRED, now);
        }
    }

    private CommandAuditLog commitApproved(
            CriticalWriteRow row,
            String approver,
            Instant now,
            CommandService.GovernedResult evaluation) {
        CommandAuditLog audit = evaluation.toDispatchedAudit();
        commandService.persistAudit(audit);
        int cas = repository.casApproved(row.id(), approver, now, audit.getCommandId(), now);
        if (cas != 1) {
            throw new ApprovalNotPendingException();
        }
        if (row.proposalId() != null && proposalHook.isPresent()) {
            CommandProposalHook.ProposalClaim claim = new CommandProposalHook.ProposalClaim(
                    row.proposalId(),
                    audit.getCommandId(),
                    row.requestedBy(),
                    evaluation.target().stored(),
                    evaluation.tag().getDataType().name(),
                    now);
            if (proposalHook.get().claimInTransaction(claim) != 1) {
                throw new CommandException(
                        CommandErrorCode.PROPOSAL_NOT_PENDING,
                        "Proposal is no longer pending",
                        HttpStatus.CONFLICT);
            }
        }
        if (row.aiSuggestionId() != null && aiSuggestionHook.isPresent()) {
            CommandAiSuggestionHook.SuggestionClaim claim =
                    new CommandAiSuggestionHook.SuggestionClaim(
                            row.aiSuggestionId(),
                            row.aiSuggestionActionIndex() == null ? 0 : row.aiSuggestionActionIndex(),
                            audit.getCommandId(),
                            row.requestedBy(),
                            evaluation.target().stored(),
                            evaluation.tag().getDataType().name(),
                            now);
            CommandAiSuggestionHook.ClaimResult claimResult =
                    aiSuggestionHook.get().claimInTransaction(claim);
            if (claimResult instanceof CommandAiSuggestionHook.ClaimResult.NotClaimed notClaimed) {
                throw new CommandException(
                        notClaimed.code(),
                        notClaimed.message(),
                        HttpStatus.valueOf(notClaimed.httpStatus()));
            }
        }
        return audit;
    }

    private void finalizeGovernedRejection(
            CriticalWriteRow row,
            String approver,
            Instant now,
            CommandProvenance provenance,
            CommandStatus auditStatus,
            String message) {
        CriticalWriteStatus rowStatus =
                auditStatus == CommandStatus.REJECTED_INTERLOCK
                        ? CriticalWriteStatus.REJECTED_INTERLOCK
                        : CriticalWriteStatus.REJECTED_VALIDATION;
        UUID commandId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(status -> {
            commandService.persistAudit(new CommandAuditLog(
                    commandId,
                    row.siteId(),
                    row.lineId(),
                    row.tagCode(),
                    row.requestedValue(),
                    row.previousValue(),
                    row.requestedBy(),
                    row.reason(),
                    auditStatus,
                    message,
                    now,
                    provenance));
            if (repository.casRejectedValidation(
                            row.id(), approver, now, message, commandId, rowStatus.asString(), now)
                    != 1) {
                throw new ApprovalNotPendingException();
            }
        });
        commandService.publishCriticalWriteEvent(requireRow(row.id()), rowStatus, now);
    }

    private void finalizeValidationRejection(
            CriticalWriteRow row,
            String approver,
            Instant now,
            CommandProvenance provenance,
            String message) {
        finalizeGovernedRejection(
                row, approver, now, provenance, CommandStatus.REJECTED_VALIDATION, message);
    }

    private void runProposalAiInspect(CriticalWriteRow row, TagMapping tag, Instant now) {
        if (row.proposalId() != null) {
            if (proposalHook.isEmpty()) {
                throw new CommandException(
                        CommandErrorCode.PROPOSAL_NOT_FOUND,
                        "Recipe proposal integration unavailable",
                        HttpStatus.NOT_FOUND);
            }
            proposalHook.get().inspectForCommand(
                    row.proposalId(), tag.getSiteId(), tag.getLineId(), tag.getTagCode(), now);
        }
        if (row.aiSuggestionId() != null) {
            if (aiSuggestionHook.isEmpty()) {
                throw new CommandException(
                        CommandErrorCode.AI_SUGGESTION_NOT_FOUND,
                        "AI suggestion integration unavailable",
                        HttpStatus.NOT_FOUND);
            }
            CommandAiSuggestionHook.SuggestionInspectionResult inspectResult =
                    aiSuggestionHook.get().inspectForCommand(
                            row.aiSuggestionId(),
                            row.aiSuggestionActionIndex(),
                            tag.getSiteId(),
                            tag.getLineId(),
                            tag.getTagCode(),
                            now);
            if (inspectResult
                    instanceof CommandAiSuggestionHook.SuggestionInspectionResult.Rejected rejected) {
                throw new CommandException(
                        rejected.code(), rejected.message(), HttpStatus.valueOf(rejected.httpStatus()));
            }
        }
    }

    private JsonNode targetJson(TagMapping tag, String stored) {
        CommandTargetValue.Parsed parsed = CommandTargetValue.fromStored(tag, stored);
        return objectMapper.valueToTree(parsed.value());
    }

    private CommandRequest toCommandRequest(CriticalWriteRow row, JsonNode target) {
        return new CommandRequest(
                row.siteId(),
                row.lineId(),
                row.tagId(),
                null,
                target,
                row.requestedBy(),
                row.reason(),
                row.proposalId(),
                row.aiSuggestionId(),
                row.aiSuggestionActionIndex());
    }

    private static CommandProvenance provenanceFrom(CriticalWriteRow row) {
        return new CommandProvenance(
                row.originType(),
                row.batchRunId(),
                row.recipeRuleId(),
                row.proposalId(),
                row.aiSuggestionId());
    }

    private CriticalWriteSummary toSummary(CriticalWriteRow row) {
        TagMapping tag = tagMappingRepository.findById(row.tagId()).orElse(null);
        String min = tag == null || tag.getMinValue() == null ? null : tag.getMinValue().toString();
        String max = tag == null || tag.getMaxValue() == null ? null : tag.getMaxValue().toString();
        Boolean writable = tag == null ? null : tag.isWritable();
        String dataType = tag == null ? null : tag.getDataType().name();
        return new CriticalWriteSummary(
                row.id(),
                row.siteId(),
                row.lineId(),
                row.tagId(),
                row.tagCode(),
                row.requestedValue(),
                row.previousValue(),
                min,
                max,
                writable,
                dataType,
                row.reason(),
                row.requestedBy(),
                row.requestedAt(),
                row.expiresAt(),
                row.status().asString(),
                row.reviewedBy(),
                row.reviewedAt(),
                row.reviewNote(),
                row.commandId(),
                row.originType().name(),
                row.proposalId(),
                row.aiSuggestionId());
    }

    private CriticalWriteRow requirePending(UUID id, Instant now) {
        CriticalWriteRow row = requireRow(id);
        if (row.status() != CriticalWriteStatus.PENDING) {
            throw notPending();
        }
        if (!row.expiresAt().isAfter(now)) {
            if (repository.expireById(id, now) == 1) {
                commandService.publishCriticalWriteEvent(requireRow(id), CriticalWriteStatus.EXPIRED, now);
            }
            throw notPending();
        }
        return row;
    }

    private CriticalWriteRow requireRow(UUID id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new CommandException(
                        CommandErrorCode.APPROVAL_NOT_FOUND,
                        "Approval request not found: " + id,
                        HttpStatus.NOT_FOUND));
    }

    private TagMapping requireTag(CriticalWriteRow row) {
        return tagMappingRepository
                .findById(row.tagId())
                .orElseThrow(() -> new CommandException(
                        CommandErrorCode.TAG_NOT_FOUND,
                        "Tag mapping not found: " + row.tagId(),
                        HttpStatus.UNPROCESSABLE_ENTITY));
    }

    private static CriticalWriteStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return CriticalWriteStatus.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw new CommandException(
                    CommandErrorCode.INVALID_PARAMETER, "Unknown status: " + raw, HttpStatus.BAD_REQUEST);
        }
    }

    private static String requestedByPattern(String requestedBy) {
        if (requestedBy == null || requestedBy.isBlank()) {
            return null;
        }
        return "%" + requestedBy.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static String requireActorId(ActorContext actor) {
        if (actor == null || actor.actorId() == null || actor.actorId().isBlank()) {
            throw new CommandException(
                    CommandErrorCode.VALIDATION_FAILED, "Actor required", HttpStatus.BAD_REQUEST);
        }
        return actor.actorId().trim();
    }

    private static void assertNotSelfReview(String requester, String reviewer) {
        if (requester != null && requester.equals(reviewer)) {
            throw new CommandException(
                    CommandErrorCode.APPROVAL_SELF_REVIEW_FORBIDDEN,
                    "Requester cannot approve or reject their own critical write",
                    HttpStatus.FORBIDDEN);
        }
    }

    private static CommandException notPending() {
        return new CommandException(
                CommandErrorCode.APPROVAL_NOT_PENDING,
                "Approval request is no longer pending",
                HttpStatus.CONFLICT);
    }

    static final class ApprovalNotPendingException extends RuntimeException {}
}
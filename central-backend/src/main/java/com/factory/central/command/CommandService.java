package com.factory.central.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.access.ActorContext;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.mqtt.MqttPublishException;
import com.factory.central.mqtt.MqttPublisher;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagMapping;
import com.factory.central.command.ai.CommandAiSuggestionHook;
import com.factory.central.command.ai.CommandAiSuggestionHook.ClaimResult;
import com.factory.central.command.ai.CommandAiSuggestionHook.SuggestionClaimedEvent;
import com.factory.central.stream.CommandUpdateEvent;
import com.factory.central.stream.CommandStreamSink;
import com.factory.central.stream.CriticalWriteStreamSink;
import com.factory.central.stream.CriticalWriteUpdateEvent;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CommandService {

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 200;
    private static final Instant AUDIT_RANGE_MIN = Instant.EPOCH;
    private static final Instant AUDIT_RANGE_MAX = Instant.parse("9999-12-31T23:59:59.999999999Z");

    private final CommandTagResolver tagResolver;
    private final LatestTagCache latestTagCache;
    private final RegistryLivenessService livenessService;
    private final InterlockEvaluator interlockEvaluator;
    private final CommandAuditWriter auditWriter;
    private final CommandAuditLogRepository auditLogRepository;
    private final CommandRejectionRecorder rejectionRecorder;
    private final MqttPublisher mqttPublisher;
    private final CommandStreamSink commandStreamSink;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Optional<CommandProposalHook> proposalHook;
    private final Optional<CommandAiSuggestionHook> aiSuggestionHook;
    private final TransactionTemplate transactionTemplate;
    private final CommandOutcomeNotifier outcomeNotifier;
    private final CriticalWriteJdbcRepository criticalWriteRepository;
    private final CriticalWriteIdGenerator criticalWriteIdGenerator;
    private final CriticalWriteStreamSink criticalWriteStreamSink;
    private final CommandProperties commandProperties;

    public CommandService(
            CommandTagResolver tagResolver,
            LatestTagCache latestTagCache,
            RegistryLivenessService livenessService,
            InterlockEvaluator interlockEvaluator,
            CommandAuditWriter auditWriter,
            CommandAuditLogRepository auditLogRepository,
            CommandRejectionRecorder rejectionRecorder,
            MqttPublisher mqttPublisher,
            CommandStreamSink commandStreamSink,
            ObjectMapper objectMapper,
            Clock clock,
            ObjectProvider<CommandProposalHook> proposalHook,
            ObjectProvider<CommandAiSuggestionHook> aiSuggestionHook,
            TransactionTemplate transactionTemplate,
            CommandOutcomeNotifier outcomeNotifier,
            CriticalWriteJdbcRepository criticalWriteRepository,
            CriticalWriteIdGenerator criticalWriteIdGenerator,
            CriticalWriteStreamSink criticalWriteStreamSink,
            CommandProperties commandProperties) {
        this.tagResolver = tagResolver;
        this.latestTagCache = latestTagCache;
        this.livenessService = livenessService;
        this.interlockEvaluator = interlockEvaluator;
        this.auditWriter = auditWriter;
        this.auditLogRepository = auditLogRepository;
        this.rejectionRecorder = rejectionRecorder;
        this.mqttPublisher = mqttPublisher;
        this.commandStreamSink = commandStreamSink;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.proposalHook = Optional.ofNullable(proposalHook.getIfAvailable());
        this.aiSuggestionHook = Optional.ofNullable(aiSuggestionHook.getIfAvailable());
        this.transactionTemplate = transactionTemplate;
        this.outcomeNotifier = outcomeNotifier;
        this.criticalWriteRepository = criticalWriteRepository;
        this.criticalWriteIdGenerator = criticalWriteIdGenerator;
        this.criticalWriteStreamSink = criticalWriteStreamSink;
        this.commandProperties = commandProperties;
    }

    public CommandAcceptedResponse submit(ActorContext actor, CommandRequest request) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        validateAiAndProposalRequest(request);
        String requestedBy = resolveRequestedBy(actor, request);
        CommandRequest resolved = new CommandRequest(
                request.siteId(),
                request.lineId(),
                request.tagId(),
                request.tagCode(),
                request.targetValue(),
                requestedBy,
                request.reason(),
                request.proposalId(),
                request.aiSuggestionId(),
                request.aiSuggestionActionIndex());

        CommandProposalHook.ProposalInspection inspection = null;
        CommandAiSuggestionHook.SuggestionInspectionResult.Valid aiInspection = null;
        CommandProvenance provenance = CommandProvenance.operator();
        if (resolved.proposalId() != null) {
            if (proposalHook.isEmpty()) {
                throw new CommandException(
                        CommandErrorCode.PROPOSAL_NOT_FOUND,
                        "Recipe proposal integration unavailable",
                        HttpStatus.NOT_FOUND);
            }
            TagMapping preTag = resolveTag(resolved);
            inspection = proposalHook.get().inspectForCommand(
                    resolved.proposalId(),
                    preTag.getSiteId(),
                    preTag.getLineId(),
                    preTag.getTagCode(),
                    now);
            provenance = CommandProvenance.recipeProposed(
                    inspection.batchRunId(), inspection.recipeRuleId(), resolved.proposalId());
        }
        if (resolved.aiSuggestionId() != null) {
            if (aiSuggestionHook.isEmpty()) {
                throw new CommandException(
                        CommandErrorCode.AI_SUGGESTION_NOT_FOUND,
                        "AI suggestion integration unavailable",
                        HttpStatus.NOT_FOUND);
            }
            TagMapping preTag = resolveTag(resolved);
            CommandAiSuggestionHook.SuggestionInspectionResult inspectResult = aiSuggestionHook.get().inspectForCommand(
                    resolved.aiSuggestionId(),
                    resolved.aiSuggestionActionIndex(),
                    preTag.getSiteId(),
                    preTag.getLineId(),
                    preTag.getTagCode(),
                    now);
            if (inspectResult
                    instanceof CommandAiSuggestionHook.SuggestionInspectionResult.Rejected rejected) {
                throw new CommandException(
                        rejected.code(), rejected.message(), HttpStatus.valueOf(rejected.httpStatus()));
            }
            aiInspection = (CommandAiSuggestionHook.SuggestionInspectionResult.Valid) inspectResult;
            provenance = CommandProvenance.aiAssisted(aiInspection.batchRunId(), resolved.aiSuggestionId());
        }

        GovernedResult result = executeGoverned(resolved, requestedBy, now, provenance, true, true);
        if (!result.success()) {
            throw result.exception();
        }

        if (result.tag().isCritical()) {
            return stageCriticalPending(result, resolved, provenance, now);
        }

        if (resolved.proposalId() != null && inspection != null) {
            UUID commandId = result.commandId();
            CommandProposalHook.ProposalClaim claim = new CommandProposalHook.ProposalClaim(
                    resolved.proposalId(),
                    commandId,
                    requestedBy,
                    result.target().stored(),
                    result.tag().getDataType().name(),
                    now);
            CommandAuditLog audit = transactionTemplate.execute(
                    status -> insertDispatchedWithProposalClaim(result, claim));
            if (audit == null) {
                throw new CommandException(
                        CommandErrorCode.PROPOSAL_NOT_PENDING,
                        "Proposal could not be claimed",
                        HttpStatus.CONFLICT);
            }
            if (!publishAndEmit(audit, result.tag(), result.target(), requestedBy, now)) {
                proposalHook.get().afterClaimed(claim);
                return acceptedResponse(audit.getCommandId());
            }
            proposalHook.get().afterClaimed(claim);
            return new CommandAcceptedResponse(commandId, CommandStatus.VALIDATED_DISPATCHED.asString());
        }

        if (resolved.aiSuggestionId() != null && aiInspection != null) {
            CommandAiSuggestionHook.SuggestionClaim claim = new CommandAiSuggestionHook.SuggestionClaim(
                    resolved.aiSuggestionId(),
                    aiInspection.matchedActionIndex(),
                    result.commandId(),
                    requestedBy,
                    result.target().stored(),
                    result.tag().getDataType().name(),
                    now);
            SuggestionClaimedEvent claimedEvent = transactionTemplate.execute(
                    status -> insertDispatchedWithAiClaim(result, claim));
            if (claimedEvent == null) {
                throw new CommandException(
                        CommandErrorCode.AI_SUGGESTION_NOT_PENDING,
                        "Suggestion could not be claimed",
                        HttpStatus.CONFLICT);
            }
            CommandAuditLog audit = auditWriter.require(result.commandId());
            if (!publishAndEmit(audit, result.tag(), result.target(), requestedBy, now)) {
                aiSuggestionHook.get().afterClaimed(claimedEvent);
                return acceptedResponse(audit.getCommandId());
            }
            aiSuggestionHook.get().afterClaimed(claimedEvent);
            return new CommandAcceptedResponse(result.commandId(), CommandStatus.VALIDATED_DISPATCHED.asString());
        }

        CommandAuditLog audit = auditWriter.insert(result.toDispatchedAudit());
        if (!publishAndEmit(audit, result.tag(), result.target(), requestedBy, now)) {
            return acceptedResponse(audit.getCommandId());
        }
        return new CommandAcceptedResponse(audit.getCommandId(), CommandStatus.VALIDATED_DISPATCHED.asString());
    }

    public RecipeCommandExecutionResult executeRecipeCommand(RecipeCommandRequest request) {
        if (request.requestedBy() == null
                || !request.requestedBy().startsWith("system:recipe:")
                || request.provenance() == null
                || request.provenance().originType() != CommandOriginType.RECIPE_AUTO) {
            throw new IllegalArgumentException("invalid recipe auto command request");
        }
        Instant now = clampCreatedAt(clock.instant(), request.minCreatedAt());
        CommandRequest commandRequest = new CommandRequest(
                request.siteId(),
                request.lineId(),
                request.tagId(),
                request.tagId() != null ? null : request.tagCode(),
                request.targetValue(),
                request.requestedBy(),
                request.reason(),
                null);
        TagMapping autoTag = resolveTag(commandRequest);
        if (autoTag.isCritical()) {
            return RecipeCommandExecutionResult.rejected(
                    null,
                    null,
                    CommandErrorCode.CRITICAL_TAG_AUTO_FORBIDDEN,
                    "Critical tags require human approval before PLC write");
        }
        GovernedResult result =
                executeGoverned(commandRequest, request.requestedBy(), now, request.provenance(), false, true);
        if (!result.success()) {
            UUID commandId = recordRecipeRejection(result);
            return RecipeCommandExecutionResult.rejected(
                    commandId, result.status(), result.exception().getCode(), result.exception().getMessage());
        }
        CommandAuditLog audit = auditWriter.insert(result.toDispatchedAudit());
        try {
            if (!publishAndEmit(audit, result.tag(), result.target(), request.requestedBy(), now)) {
                return RecipeCommandExecutionResult.accepted(audit.getCommandId());
            }
        } catch (CommandException ex) {
            notifyRecipeAutoOutcome(audit.getCommandId(), request.provenance(), CommandStatus.FAILED_EDGE, audit.getCreatedAt());
            return RecipeCommandExecutionResult.rejected(
                    audit.getCommandId(),
                    CommandStatus.FAILED_EDGE,
                    ex.getCode(),
                    ex.getMessage());
        }
        return RecipeCommandExecutionResult.accepted(audit.getCommandId());
    }

    public boolean hasInFlightCommand(String siteId, String lineId, String tagCode) {
        return auditLogRepository.hasInFlightCommand(siteId, lineId, tagCode);
    }

    public long countRecipeAutoSince(UUID batchRunId, UUID recipeRuleId, Instant since) {
        return auditLogRepository.countRecipeAutoSince(batchRunId, recipeRuleId, since);
    }

    public long countRecipeAutoInBatch(UUID batchRunId, UUID recipeRuleId) {
        return auditLogRepository.countRecipeAutoInBatch(batchRunId, recipeRuleId);
    }

    public CommandAuditPageResponse listAudit(
            String siteId,
            String lineId,
            String tagCode,
            String status,
            String requestedBy,
            String createdFromRaw,
            String createdToRaw,
            String originTypeRaw,
            UUID batchRunId,
            Integer page,
            Integer size) {
        CommandStatus parsedStatus = null;
        if (status != null && !status.isBlank()) {
            try {
                parsedStatus = CommandStatus.fromString(status);
            } catch (IllegalArgumentException ex) {
                throw new CommandException(
                        CommandErrorCode.INVALID_PARAMETER,
                        "Unknown status: " + status,
                        HttpStatus.BAD_REQUEST);
            }
        }
        CommandOriginType originType = null;
        if (originTypeRaw != null && !originTypeRaw.isBlank()) {
            try {
                originType = CommandOriginType.fromString(originTypeRaw);
            } catch (IllegalArgumentException ex) {
                throw new CommandException(
                        CommandErrorCode.INVALID_PARAMETER,
                        "Unknown originType: " + originTypeRaw,
                        HttpStatus.BAD_REQUEST);
            }
        }
        String actorFilter =
                requestedBy == null || requestedBy.isBlank() ? null : requestedBy.trim();
        String requestedByPattern =
                actorFilter == null ? null : "%" + actorFilter.toLowerCase(Locale.ROOT) + "%";
        Instant createdFrom = parseOptionalInstant(createdFromRaw, "createdFrom");
        Instant createdTo = parseOptionalInstant(createdToRaw, "createdTo");
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new CommandException(
                    CommandErrorCode.INVALID_PARAMETER,
                    "createdFrom must not be after createdTo",
                    HttpStatus.BAD_REQUEST);
        }
        Instant createdFromBound = createdFrom != null ? createdFrom : AUDIT_RANGE_MIN;
        Instant createdToBound = createdTo != null ? createdTo : AUDIT_RANGE_MAX;
        int pageIndex = page == null || page < 0 ? 0 : page;
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        long total = auditLogRepository.countFiltered(
                siteId,
                lineId,
                tagCode,
                parsedStatus,
                originType,
                batchRunId,
                requestedByPattern,
                createdFromBound,
                createdToBound);
        List<CommandAuditResponse> items = auditLogRepository
                .findFiltered(
                        siteId,
                        lineId,
                        tagCode,
                        parsedStatus,
                        originType,
                        batchRunId,
                        requestedByPattern,
                        createdFromBound,
                        createdToBound,
                        PageRequest.of(pageIndex, pageSize))
                .stream()
                .map(CommandAuditResponse::from)
                .toList();
        return CommandAuditPageResponse.of(items, pageIndex, pageSize, total);
    }

    GovernedResult evaluateGoverned(
            CommandRequest request,
            String requestedBy,
            Instant now,
            CommandProvenance provenance) {
        return executeGoverned(request, requestedBy, now, provenance, true, false);
    }

    boolean publishDispatchedCommand(
            CommandAuditLog audit,
            TagMapping tag,
            String storedValue,
            String issuedBy,
            Instant now) {
        CommandTargetValue.Parsed target = CommandTargetValue.fromStored(tag, storedValue);
        return publishAndEmit(audit, tag, target, issuedBy, now);
    }

    void persistAudit(CommandAuditLog audit) {
        auditWriter.insertFlushing(audit);
    }

    private GovernedResult executeGoverned(
            CommandRequest request,
            String requestedBy,
            Instant now,
            CommandProvenance provenance,
            boolean allowProposalMismatchOnTagResolve,
            boolean recordRejections) {
        TagMapping tag;
        try {
            tag = resolveTag(request);
        } catch (CommandException ex) {
            if (CommandErrorCode.TAG_NOT_FOUND.equals(ex.getCode())) {
                rejectionRecorder.rejectUnknownTagAndThrow(request, requestedBy, now, ex);
            }
            throw ex;
        }

        Optional<LatestTagState> latest =
                latestTagCache.get(tag.getSiteId(), tag.getLineId(), tag.getTagCode());
        String previousValue = latest
                .map(state -> state.value() == null ? null : String.valueOf(state.value()))
                .orElse(null);

        CommandTargetValue.Parsed target = null;
        try {
            if (!livenessService.isLive(tag)) {
                throw validationEx(
                        CommandErrorCode.TAG_NOT_ACTIVE,
                        "Tag is not ACTIVE for site/line: " + tag.getTagCode(),
                        "tagCode",
                        "tag, line, and site must all be ACTIVE");
            }
            target = CommandTargetValue.parse(tag, request.targetValue());
            if (!tag.isWritable()) {
                throw validationEx(
                        CommandErrorCode.TAG_NOT_WRITABLE,
                        "Tag is not writable: " + tag.getTagCode(),
                        "tagCode",
                        "tag is not writable");
            }
            CommandTargetValue.assertWithinBounds(tag, target.value());
            NodeWriteGuard.check(
                    tag.getDataType(),
                    latest.map(LatestTagState::observedDataType).orElse(null),
                    latest.map(LatestTagState::nodeWritable).orElse(null));
        } catch (CommandException ex) {
            if (ex.getStatus() == HttpStatus.UNPROCESSABLE_ENTITY) {
                if (!recordRejections) {
                    return GovernedResult.failed(
                            tag,
                            provenance,
                            previousValue,
                            target,
                            now,
                            requestedBy,
                            request.reason(),
                            request,
                            CommandStatus.REJECTED_VALIDATION,
                            ex);
                }
                if (provenance.originType() == CommandOriginType.RECIPE_PROPOSED
                        || provenance.originType() == CommandOriginType.AI_ASSISTED) {
                    rejectionRecorder.rejectWithProvenance(
                            tag,
                            request,
                            requestedBy,
                            previousValue,
                            now,
                            CommandStatus.REJECTED_VALIDATION,
                            provenance,
                            ex);
                } else if (provenance.originType() == CommandOriginType.RECIPE_AUTO) {
                    return GovernedResult.failed(
                            tag,
                            provenance,
                            previousValue,
                            null,
                            now,
                            request.requestedBy(),
                            request.reason(),
                            request,
                            CommandStatus.REJECTED_VALIDATION,
                            ex);
                } else {
                    rejectionRecorder.rejectAndThrow(
                            tag, request, requestedBy, previousValue, now, CommandStatus.REJECTED_VALIDATION, ex);
                }
            }
            if (allowProposalMismatchOnTagResolve) {
                throw ex;
            }
            throw ex;
        }

        Optional<String> interlock = interlockEvaluator.evaluate(
                tag.getInterlockRuleKey(), new InterlockContext(tag, target.value(), latestTagCache));
        if (interlock.isPresent()) {
            CommandException ex = new CommandException(
                    CommandErrorCode.INTERLOCK_REJECTED,
                    interlock.get(),
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    null,
                    List.of(new CommandErrorResponse.FieldErrorDetail("interlock", interlock.get())));
            if (!recordRejections) {
                return GovernedResult.failed(
                        tag,
                        provenance,
                        previousValue,
                        target,
                        now,
                        requestedBy,
                        request.reason(),
                        request,
                        CommandStatus.REJECTED_INTERLOCK,
                        ex);
            }
            if (provenance.originType() == CommandOriginType.RECIPE_PROPOSED
                    || provenance.originType() == CommandOriginType.AI_ASSISTED) {
                rejectionRecorder.rejectWithProvenance(
                        tag,
                        request,
                        requestedBy,
                        previousValue,
                        now,
                        CommandStatus.REJECTED_INTERLOCK,
                        provenance,
                        ex);
            } else if (provenance.originType() == CommandOriginType.RECIPE_AUTO) {
                return GovernedResult.failed(
                        tag,
                        provenance,
                        previousValue,
                        target,
                        now,
                        request.requestedBy(),
                        request.reason(),
                        request,
                        CommandStatus.REJECTED_INTERLOCK,
                        ex);
            }
            rejectionRecorder.rejectAndThrow(
                    tag, request, requestedBy, previousValue, now, CommandStatus.REJECTED_INTERLOCK, ex);
        }

        return GovernedResult.success(tag, provenance, previousValue, target, now, requestedBy, request.reason(), request);
    }

    private CommandAuditLog insertDispatchedWithProposalClaim(
            GovernedResult result, CommandProposalHook.ProposalClaim claim) {
        CommandAuditLog audit = auditWriter.insertFlushing(result.toDispatchedAudit());
        int claimed = proposalHook.orElseThrow().claimInTransaction(claim);
        if (claimed != 1) {
            throw new CommandException(
                    CommandErrorCode.PROPOSAL_NOT_PENDING,
                    "Proposal is no longer pending",
                    HttpStatus.CONFLICT);
        }
        return audit;
    }

    private SuggestionClaimedEvent insertDispatchedWithAiClaim(
            GovernedResult result, CommandAiSuggestionHook.SuggestionClaim claim) {
        auditWriter.insertFlushing(result.toDispatchedAudit());
        ClaimResult claimResult = aiSuggestionHook.orElseThrow().claimInTransaction(claim);
        if (claimResult instanceof ClaimResult.NotClaimed notClaimed) {
            throw new CommandException(
                    notClaimed.code(), notClaimed.message(), HttpStatus.valueOf(notClaimed.httpStatus()));
        }
        return ((ClaimResult.Claimed) claimResult).event();
    }

    private static void validateAiAndProposalRequest(CommandRequest request) {
        if (request.proposalId() != null && request.aiSuggestionId() != null) {
            throw new CommandException(
                    CommandErrorCode.VALIDATION_FAILED,
                    "proposalId and aiSuggestionId are mutually exclusive",
                    HttpStatus.BAD_REQUEST,
                    null,
                    List.of(new CommandErrorResponse.FieldErrorDetail(
                            "aiSuggestionId", "must not be set when proposalId is present")));
        }
        if (request.aiSuggestionActionIndex() != null && request.aiSuggestionId() == null) {
            throw new CommandException(
                    CommandErrorCode.VALIDATION_FAILED,
                    "aiSuggestionActionIndex requires aiSuggestionId",
                    HttpStatus.BAD_REQUEST,
                    null,
                    List.of(new CommandErrorResponse.FieldErrorDetail(
                            "aiSuggestionActionIndex", "requires aiSuggestionId")));
        }
    }

    private UUID recordRecipeRejection(GovernedResult result) {
        CommandAuditLog audit = auditWriter.insert(new CommandAuditLog(
                UUID.randomUUID(),
                result.tag().getSiteId(),
                result.tag().getLineId(),
                result.tag().getTagCode(),
                result.target() == null
                        ? stringifyTargetFallback(result.request())
                        : result.target().stored(),
                result.previousValue(),
                result.requestedBy(),
                result.reason(),
                result.status(),
                result.exception().getMessage(),
                result.now(),
                result.provenance()));
        notifyRecipeAutoOutcome(audit.getCommandId(), result.provenance(), result.status(), result.now());
        commandStreamSink.publishCommand(new CommandUpdateEvent(
                audit.getCommandId().toString(),
                audit.getSiteId(),
                audit.getLineId(),
                audit.getTagCode(),
                result.status().asString(),
                null,
                result.exception().getMessage(),
                result.now()));
        return audit.getCommandId();
    }

    /**
     * Publishes the command to MQTT and emits VALIDATED_DISPATCHED on success.
     *
     * @return {@code false} when publish failed but the audit row is already terminal (e.g. ACKED race)
     */
    private boolean publishAndEmit(
            CommandAuditLog audit,
            TagMapping tag,
            CommandTargetValue.Parsed target,
            String requestedBy,
            Instant now) {
        String topic = "site/" + audit.getSiteId() + "/line/" + audit.getLineId() + "/commands";
        CommandMqttPayload payload = new CommandMqttPayload(
                audit.getCommandId(),
                audit.getSiteId(),
                audit.getLineId(),
                audit.getTagCode(),
                tag.getProtocol().name(),
                tag.getExternalAddress(),
                tag.getDataType().name(),
                target.value(),
                requestedBy,
                now);
        try {
            mqttPublisher.publish(topic, objectMapper.writeValueAsString(payload));
        } catch (JsonProcessingException ex) {
            handlePublishFailure(audit, "MQTT publish failed: payload serialization error");
            return false;
        } catch (MqttPublishException ex) {
            handlePublishFailure(audit, "MQTT publish failed: " + rootMessage(ex));
            return false;
        }

        emit(audit, CommandStatus.VALIDATED_DISPATCHED, null, null, now);
        return true;
    }

    private CommandAcceptedResponse acceptedResponse(UUID commandId) {
        CommandAuditLog current = auditWriter.require(commandId);
        return new CommandAcceptedResponse(commandId, current.getStatus().asString());
    }

    private void handlePublishFailure(CommandAuditLog audit, String reason) {
        Instant now = clock.instant();
        int updated = auditWriter.transitionFromDispatched(
                audit.getCommandId(), CommandStatus.FAILED_EDGE, null, reason, now);
        if (updated == 1) {
            emit(audit, CommandStatus.FAILED_EDGE, null, reason, now);
            notifyRecipeAutoOutcome(
                    audit.getCommandId(),
                    new CommandProvenance(
                            audit.getOriginType(),
                            audit.getBatchRunId(),
                            audit.getRecipeRuleId(),
                            audit.getProposalId(),
                            audit.getAiSuggestionId()),
                    CommandStatus.FAILED_EDGE,
                    audit.getCreatedAt());
            throw new CommandException(
                    CommandErrorCode.MQTT_PUBLISH_FAILED,
                    reason,
                    HttpStatus.SERVICE_UNAVAILABLE,
                    audit.getCommandId(),
                    List.of());
        }
        CommandAuditLog current = auditWriter.require(audit.getCommandId());
        if (current.getStatus() == CommandStatus.ACKED) {
            return;
        }
        throw new CommandException(
                CommandErrorCode.MQTT_PUBLISH_FAILED,
                reason,
                HttpStatus.SERVICE_UNAVAILABLE,
                audit.getCommandId(),
                List.of());
    }

    private void notifyRecipeAutoOutcome(
            UUID commandId, CommandProvenance provenance, CommandStatus status, Instant createdAt) {
        if (provenance == null || provenance.originType() != CommandOriginType.RECIPE_AUTO) {
            return;
        }
        outcomeNotifier.notifyTerminal(new CommandOutcomeEvent(
                commandId,
                provenance.batchRunId(),
                provenance.recipeRuleId(),
                CommandOriginType.RECIPE_AUTO,
                status,
                createdAt));
    }

    private TagMapping resolveTag(CommandRequest request) {
        return tagResolver.resolve(request);
    }

    private static String resolveRequestedBy(ActorContext actor, CommandRequest request) {
        if (actor != null && actor.actorId() != null && !actor.actorId().isBlank()) {
            return actor.actorId().trim();
        }
        if (request.requestedBy() != null && !request.requestedBy().isBlank()) {
            return request.requestedBy().trim();
        }
        return actor == null ? null : actor.actorId();
    }

    private Instant clampCreatedAt(Instant now, Instant minCreatedAt) {
        Instant truncated = now.truncatedTo(ChronoUnit.MICROS);
        if (minCreatedAt == null) {
            return truncated;
        }
        return truncated.isBefore(minCreatedAt) ? minCreatedAt : truncated;
    }

    private Instant parseOptionalInstant(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeException ex) {
            throw new CommandException(
                    CommandErrorCode.INVALID_PARAMETER,
                    "Invalid " + fieldName + ": " + value,
                    HttpStatus.BAD_REQUEST);
        }
    }

    private void emit(
            CommandAuditLog audit, CommandStatus status, Object appliedValue, String errorMessage, Instant at) {
        commandStreamSink.publishCommand(new CommandUpdateEvent(
                audit.getCommandId().toString(),
                audit.getSiteId(),
                audit.getLineId(),
                audit.getTagCode(),
                status.asString(),
                appliedValue,
                errorMessage,
                at));
    }

    private static CommandException validationEx(String code, String message, String field, String detail) {
        return new CommandException(
                code,
                message,
                HttpStatus.UNPROCESSABLE_ENTITY,
                null,
                List.of(new CommandErrorResponse.FieldErrorDetail(field, detail)));
    }

    private static String stringifyTargetFallback(CommandRequest request) {
        JsonNode node = request.targetValue();
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isValueNode()) {
            return node.asText();
        }
        return node.toString();
    }

    private static String rootMessage(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    record GovernedResult(
            boolean success,
            TagMapping tag,
            CommandProvenance provenance,
            String previousValue,
            CommandTargetValue.Parsed target,
            Instant now,
            String requestedBy,
            String reason,
            CommandRequest request,
            CommandStatus status,
            CommandException exception,
            UUID commandId) {

        static GovernedResult success(
                TagMapping tag,
                CommandProvenance provenance,
                String previousValue,
                CommandTargetValue.Parsed target,
                Instant now,
                String requestedBy,
                String reason,
                CommandRequest request) {
            return new GovernedResult(
                    true,
                    tag,
                    provenance,
                    previousValue,
                    target,
                    now,
                    requestedBy,
                    reason,
                    request,
                    CommandStatus.VALIDATED_DISPATCHED,
                    null,
                    UUID.randomUUID());
        }

        static GovernedResult failed(
                TagMapping tag,
                CommandProvenance provenance,
                String previousValue,
                CommandTargetValue.Parsed target,
                Instant now,
                String requestedBy,
                String reason,
                CommandRequest request,
                CommandStatus status,
                CommandException exception) {
            return new GovernedResult(
                    false,
                    tag,
                    provenance,
                    previousValue,
                    target,
                    now,
                    requestedBy,
                    reason,
                    request,
                    status,
                    exception,
                    UUID.randomUUID());
        }

        CommandAuditLog toDispatchedAudit() {
            return new CommandAuditLog(
                    commandId,
                    tag.getSiteId(),
                    tag.getLineId(),
                    tag.getTagCode(),
                    target.stored(),
                    previousValue,
                    requestedBy,
                    reason.trim(),
                    CommandStatus.VALIDATED_DISPATCHED,
                    null,
                    now,
                    provenance);
        }
    }

    private CommandAcceptedResponse stageCriticalPending(
            GovernedResult result,
            CommandRequest resolved,
            CommandProvenance provenance,
            Instant now) {
        for (CriticalWriteRow expired : criticalWriteRepository.expirePendingForTag(
                result.tag().getSiteId(),
                result.tag().getLineId(),
                result.tag().getTagCode(),
                now)) {
            publishCriticalWriteEvent(expired, CriticalWriteStatus.EXPIRED, now);
        }
        UUID id = criticalWriteIdGenerator.newId();
        Instant expiresAt = now.plusMillis(commandProperties.getCriticalApprovalTtlMs());
        CriticalWriteRow row = new CriticalWriteRow(
                id,
                result.tag().getSiteId(),
                result.tag().getLineId(),
                result.tag().getId(),
                result.tag().getTagCode(),
                result.target().stored(),
                result.previousValue(),
                result.reason().trim(),
                result.requestedBy(),
                now,
                expiresAt,
                CriticalWriteStatus.PENDING,
                null,
                null,
                null,
                null,
                provenance.originType(),
                provenance.batchRunId(),
                provenance.recipeRuleId(),
                provenance.proposalId(),
                provenance.aiSuggestionId(),
                resolved.aiSuggestionActionIndex());
        criticalWriteRepository.insertPending(row);
        publishCriticalWriteEvent(row, CriticalWriteStatus.PENDING, now);
        return new CommandAcceptedResponse(null, "PENDING_APPROVAL", id);
    }

    void publishCriticalWriteEvent(CriticalWriteRow row, CriticalWriteStatus status, Instant occurredAt) {
        criticalWriteStreamSink.publishCriticalWriteUpdate(new CriticalWriteUpdateEvent(
                row.id().toString(),
                row.siteId(),
                row.lineId(),
                row.tagCode(),
                status.asString(),
                row.requestedValue(),
                row.requestedBy(),
                row.reviewedBy(),
                row.commandId() == null ? null : row.commandId().toString(),
                row.reviewNote(),
                occurredAt));
    }
}
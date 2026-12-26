package com.factory.central.recipe.service;

import com.factory.central.command.read.RecipeCommandAuditReadPort;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.persistence.RecipeExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.signal.DeadbandCompatibilityEvaluator;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.recipe.signal.RecipeTrackedTagResolver;
import com.factory.central.recipe.web.dto.RecipeDtos;
import com.factory.central.recipe.web.dto.RecipeDtos.ExecutionLogItem;
import com.factory.central.recipe.web.dto.RecipeDtos.ExecutionLogPage;
import com.factory.central.recipe.web.dto.RecipeDtos.LiveToggleResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionDetailResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionSummaryResponse;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.stream.RecipeStreamEvent;
import com.factory.central.stream.RecipeStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RecipeService {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeExecutionLogJdbcRepository executionLogRepository;
    private final RecipeIdGenerator idGenerator;
    private final RecipeConditionValidator conditionValidator;
    private final RecipeVersionCanonicalHash canonicalHash;
    private final DeadbandCompatibilityEvaluator deadbandEvaluator;
    private final RecipeTrackedTagResolver tagResolver;
    private final RuleAstValidator astValidator;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final RecipeCommandAuditReadPort auditReadPort;
    private final LineSignalEngine lineSignalEngine;
    private final RecipeStreamSink recipeStreamSink;
    private final Clock clock;
    private final com.factory.central.recipe.RecipeProperties properties;

    public RecipeService(
            RecipeJdbcRepository recipeRepository,
            RecipeExecutionLogJdbcRepository executionLogRepository,
            RecipeIdGenerator idGenerator,
            RecipeConditionValidator conditionValidator,
            RecipeVersionCanonicalHash canonicalHash,
            DeadbandCompatibilityEvaluator deadbandEvaluator,
            RecipeTrackedTagResolver tagResolver,
            RuleAstValidator astValidator,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            RecipeCommandAuditReadPort auditReadPort,
            @Lazy LineSignalEngine lineSignalEngine,
            @Lazy RecipeStreamSink recipeStreamSink,
            Clock clock,
            com.factory.central.recipe.RecipeProperties properties) {
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.idGenerator = idGenerator;
        this.conditionValidator = conditionValidator;
        this.canonicalHash = canonicalHash;
        this.deadbandEvaluator = deadbandEvaluator;
        this.tagResolver = tagResolver;
        this.astValidator = astValidator;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.auditReadPort = auditReadPort;
        this.lineSignalEngine = lineSignalEngine;
        this.recipeStreamSink = recipeStreamSink;
        this.clock = clock;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<RecipeResponse> listRecipes(String siteId, String lineId) {
        requireScope(siteId, lineId);
        return recipeRepository.listBySiteLine(siteId.trim(), lineId.trim()).stream()
                .map(this::toRecipeResponse)
                .toList();
    }

    @Transactional
    public RecipeResponse createRecipe(RecipeDtos.RecipeCreateRequest request, String actorId) {
        requireScope(request.siteId(), request.lineId());
        if (scopeLookup.findLine(request.siteId().trim(), request.lineId().trim()).isEmpty()) {
            throw notFound(RecipeErrorCode.LINE_NOT_FOUND, "Line not found");
        }
        Instant now = now();
        Recipe recipe = new Recipe(
                idGenerator.newId(),
                request.siteId().trim(),
                request.lineId().trim(),
                request.code().trim(),
                request.name().trim(),
                request.description(),
                actorId,
                now,
                false,
                null,
                0L,
                null,
                null,
                null,
                0);
        recipeRepository.insertRecipe(recipe);
        RecipeVersion draft = new RecipeVersion(
                idGenerator.newId(),
                recipe.id(),
                1,
                RecipeVersionStatus.DRAFT,
                null,
                null,
                0,
                0,
                null,
                null,
                actorId,
                now,
                null,
                null);
        recipeRepository.insertVersion(draft);
        return toRecipeResponse(recipe);
    }

    @Transactional(readOnly = true)
    public RecipeResponse getRecipe(UUID recipeId) {
        return toRecipeResponse(requireRecipe(recipeId));
    }

    @Transactional
    public RecipeResponse updateRecipe(UUID recipeId, RecipeDtos.RecipeUpdateRequest request) {
        Recipe recipe = recipeRepository.lockRecipeForUpdate(recipeId).orElseThrow(() -> notFoundRecipe());
        recipeRepository.updateHeader(recipe.id(), request.name().trim(), request.description());
        return toRecipeResponse(requireRecipe(recipeId));
    }

    @Transactional(readOnly = true)
    public List<RecipeVersionSummaryResponse> listVersions(UUID recipeId) {
        requireRecipe(recipeId);
        return recipeRepository.listVersions(recipeId).stream().map(this::toSummary).toList();
    }

    @Transactional
    public RecipeVersionDetailResponse createVersion(
            UUID recipeId, RecipeDtos.RecipeVersionCreateRequest request, String actorId) {
        Recipe recipe = recipeRepository.lockRecipeForUpdate(recipeId).orElseThrow(() -> notFoundRecipe());
        if (recipeRepository.findDraft(recipeId).isPresent()) {
            throw conflict(RecipeErrorCode.RECIPE_DRAFT_EXISTS, "A draft version already exists");
        }
        if (recipeRepository.findApproved(recipeId).isPresent()) {
            throw conflict(
                    RecipeErrorCode.RECIPE_APPROVED_EXISTS,
                    "Archive the approved version before creating a new draft");
        }
        RecipeVersion source = null;
        if (request != null && request.cloneFromVersionId() != null) {
            source = recipeRepository
                    .findVersion(request.cloneFromVersionId())
                    .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Clone source not found"));
            if (!source.recipeId().equals(recipeId)) {
                throw unprocessable(RecipeErrorCode.RECIPE_LINE_MISMATCH, "Clone source belongs to another recipe");
            }
        }
        Instant now = now();
        RecipeVersion draft = new RecipeVersion(
                idGenerator.newId(),
                recipeId,
                recipeRepository.maxVersionNumber(recipeId) + 1,
                RecipeVersionStatus.DRAFT,
                source == null ? null : source.condition(),
                source == null ? null : source.action(),
                source == null ? 0 : source.dwellSeconds(),
                source == null ? 0 : source.cooldownSeconds(),
                source == null || source.action() == null ? null : source.action().maxDeltaPerCommand(),
                null,
                actorId,
                now,
                null,
                null);
        recipeRepository.insertVersion(draft);
        return toDetail(recipe, draft);
    }

    @Transactional(readOnly = true)
    public RecipeVersionDetailResponse getVersion(UUID versionId) {
        RecipeVersion version = recipeRepository
                .findVersion(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        return toDetail(requireRecipe(version.recipeId()), version);
    }

    @Transactional
    public RecipeVersionDetailResponse updateVersion(UUID versionId, RecipeDtos.RecipeVersionUpdateRequest request) {
        RecipeVersion version = recipeRepository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (version.status() != RecipeVersionStatus.DRAFT) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_NOT_DRAFT, "Only DRAFT versions can be edited");
        }
        Recipe recipe = recipeRepository.lockRecipeForUpdate(version.recipeId()).orElseThrow(() -> notFoundRecipe());
        RuleAction action = request.action();
        conditionValidator.validateDraftPayload(recipe.siteId(), recipe.lineId(), request.condition(), action);
        RecipeVersion updated = new RecipeVersion(
                version.id(),
                version.recipeId(),
                version.versionNumber(),
                version.status(),
                request.condition(),
                action,
                request.dwellSeconds() == null ? version.dwellSeconds() : request.dwellSeconds(),
                request.cooldownSeconds() == null ? version.cooldownSeconds() : request.cooldownSeconds(),
                action == null ? null : action.maxDeltaPerCommand(),
                null,
                version.createdBy(),
                version.createdAt(),
                null,
                null);
        recipeRepository.updateDraft(updated);
        return toDetail(recipe, updated);
    }

    @Transactional
    public RecipeVersionDetailResponse approveVersion(UUID versionId, String actorId) {
        RecipeVersion version = recipeRepository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (version.status() != RecipeVersionStatus.DRAFT) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_NOT_DRAFT, "Only DRAFT versions can be approved");
        }
        Recipe recipe = recipeRepository.lockRecipeForUpdate(version.recipeId()).orElseThrow(() -> notFoundRecipe());
        recipeRepository.listVersions(recipe.id()).forEach(v -> recipeRepository.lockVersionForUpdate(v.id()));
        if (actorId.equals(version.createdBy())) {
            throw new RecipeException(
                    RecipeErrorCode.SELF_APPROVAL_FORBIDDEN,
                    "Creator cannot approve their own draft",
                    HttpStatus.FORBIDDEN);
        }
        conditionValidator.validateForApproveOrLive(
                recipe.siteId(), recipe.lineId(), version.condition(), version.action());
        Instant now = now();
        if (recipe.live()) {
            recipeRepository.clearLive(recipe.id(), "VERSION_SUPERSEDED", actorId, now);
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                        recipe.siteId(), recipe.lineId(), recipe.id(), recipe.liveVersionId(), false, "VERSION_SUPERSEDED"));
            });
        }
        recipeRepository.findApproved(recipe.id()).ifPresent(approved -> recipeRepository.archiveVersion(approved.id()));
        String hash = canonicalHash.compute(recipe, version);
        if (recipeRepository.approveDraft(version.id(), actorId, now, hash) != 1) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_NOT_DRAFT, "Draft could not be approved");
        }
        return toDetail(requireRecipe(recipe.id()), recipeRepository.findVersion(version.id()).orElseThrow());
    }

    @Transactional
    public RecipeVersionDetailResponse archiveVersion(UUID versionId, String actorId) {
        RecipeVersion version = recipeRepository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (version.status() == RecipeVersionStatus.ARCHIVED) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_ALREADY_ARCHIVED, "Version is already archived");
        }
        Recipe recipe = recipeRepository.lockRecipeForUpdate(version.recipeId()).orElseThrow(() -> notFoundRecipe());
        Instant now = now();
        if (recipe.live() && version.id().equals(recipe.liveVersionId())) {
            recipeRepository.clearLive(recipe.id(), "VERSION_ARCHIVED", actorId, now);
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                        recipe.siteId(), recipe.lineId(), recipe.id(), version.id(), false, "VERSION_ARCHIVED"));
            });
        }
        if (recipeRepository.archiveVersion(version.id()) != 1) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_IMMUTABLE, "Version could not be archived");
        }
        return toDetail(requireRecipe(recipe.id()), recipeRepository.findVersion(version.id()).orElseThrow());
    }

    @Transactional
    public LiveToggleResponse toggleLive(UUID recipeId, boolean live, String actorId) {
        Recipe recipe = recipeRepository.lockRecipeForUpdate(recipeId).orElseThrow(() -> notFoundRecipe());
        Instant now = now();
        if (live) {
            if (recipe.live()) {
                throw conflict(RecipeErrorCode.RECIPE_ALREADY_LIVE, "Recipe is already Live");
            }
            if (!livenessService.isLineLive(recipe.siteId(), recipe.lineId())) {
                throw unprocessable(RecipeErrorCode.LINE_NOT_ACTIVE, "Line is not ACTIVE");
            }
            RecipeVersion approved = recipeRepository
                    .findApproved(recipe.id())
                    .orElseThrow(() -> conflict(RecipeErrorCode.RECIPE_NOT_APPROVED, "Live requires an APPROVED version"));
            conditionValidator.validateForApproveOrLive(
                    recipe.siteId(), recipe.lineId(), approved.condition(), approved.action());
            assertTrackedTagLimit(recipe, approved);
            long nextEpoch = recipe.liveEpoch() + 1;
            recipeRepository.setLive(recipe.id(), approved.id(), nextEpoch, actorId, now);
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                        recipe.siteId(), recipe.lineId(), recipe.id(), approved.id(), true, null));
            });
        } else {
            if (!recipe.live()) {
                throw conflict(RecipeErrorCode.RECIPE_NOT_LIVE, "Recipe is not Live");
            }
            recipeRepository.clearLive(recipe.id(), null, actorId, now);
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                        recipe.siteId(), recipe.lineId(), recipe.id(), recipe.liveVersionId(), false, null));
            });
        }
        Recipe updated = requireRecipe(recipeId);
        return new LiveToggleResponse(
                updated.id(),
                updated.live(),
                updated.liveVersionId(),
                updated.liveEpoch(),
                updated.notLiveReason(),
                updated.liveChangedBy(),
                updated.liveChangedAt());
    }

    @Transactional(readOnly = true)
    public ExecutionLogPage listExecutions(UUID recipeId, Integer page, Integer size, String outcome) {
        requireRecipe(recipeId);
        int pageIndex = page == null || page < 0 ? 0 : page;
        int pageSize = size == null ? 50 : Math.min(Math.max(size, 1), 200);
        String outcomeFilter = outcome == null || outcome.isBlank() ? null : outcome.trim();
        long total = executionLogRepository.countByRecipe(recipeId, outcomeFilter);
        List<RecipeExecutionLog> rows =
                executionLogRepository.listByRecipe(recipeId, outcomeFilter, pageSize, pageIndex * pageSize);
        List<UUID> commandIds = rows.stream().map(RecipeExecutionLog::commandId).filter(id -> id != null).toList();
        Map<UUID, RecipeCommandAuditReadPort.CommandStatusSnapshot> statuses =
                auditReadPort.findStatusesByCommandIds(commandIds);
        List<ExecutionLogItem> items = new ArrayList<>();
        for (RecipeExecutionLog row : rows) {
            RecipeCommandAuditReadPort.CommandStatusSnapshot snap =
                    row.commandId() == null ? null : statuses.get(row.commandId());
            items.add(new ExecutionLogItem(
                    row.id(),
                    row.recipeId(),
                    row.recipeVersionId(),
                    row.triggeredAt(),
                    row.outcome().name(),
                    row.detail(),
                    row.liveEpoch(),
                    row.commandId(),
                    snap == null ? null : snap.status(),
                    snap == null ? null : snap.rejectionReason(),
                    row.inputVector()));
        }
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return new ExecutionLogPage(items, pageIndex, pageSize, total, totalPages);
    }

    private void assertTrackedTagLimit(Recipe recipe, RecipeVersion candidate) {
        List<RecipeVersion> liveVersions = new ArrayList<>();
        liveVersions.add(candidate);
        for (Recipe live : recipeRepository.listLiveBySiteLine(recipe.siteId(), recipe.lineId())) {
            if (live.liveVersionId() != null) {
                recipeRepository.findVersion(live.liveVersionId()).ifPresent(liveVersions::add);
            }
        }
        Set<String> tags = new HashSet<>();
        for (RecipeVersion version : liveVersions) {
            if (version.condition() != null) {
                tags.addAll(astValidator.referencedTagCodes(version.condition()));
            }
            if (version.action() != null && version.action().targetTagCode() != null) {
                tags.add(version.action().targetTagCode());
            }
        }
        if (tags.size() > properties.getSignal().getMaxTrackedTagsPerLine()) {
            throw unprocessable(
                    RecipeErrorCode.TRACKED_TAG_LIMIT_EXCEEDED,
                    "Live recipes on this line exceed the tracked tag limit");
        }
        tagResolver.resolve(recipe.siteId(), recipe.lineId(), liveVersions);
    }

    private RecipeResponse toRecipeResponse(Recipe recipe) {
        return new RecipeResponse(
                recipe.id(),
                recipe.siteId(),
                recipe.lineId(),
                recipe.code(),
                recipe.name(),
                recipe.description(),
                recipe.ownerActorId(),
                recipe.createdAt(),
                recipe.live(),
                recipe.liveVersionId(),
                recipe.liveEpoch(),
                recipe.notLiveReason(),
                recipe.liveChangedBy(),
                recipe.liveChangedAt(),
                recipeRepository.listVersions(recipe.id()).stream().map(this::toSummary).toList());
    }

    private RecipeVersionSummaryResponse toSummary(RecipeVersion version) {
        return new RecipeVersionSummaryResponse(
                version.id(),
                version.recipeId(),
                version.versionNumber(),
                version.status(),
                version.configHash(),
                version.createdBy(),
                version.createdAt(),
                version.approvedBy(),
                version.approvedAt());
    }

    private RecipeVersionDetailResponse toDetail(Recipe recipe, RecipeVersion version) {
        return new RecipeVersionDetailResponse(
                version.id(),
                version.recipeId(),
                recipe.siteId(),
                recipe.lineId(),
                recipe.code(),
                version.versionNumber(),
                version.status(),
                version.condition(),
                version.action(),
                version.dwellSeconds(),
                version.cooldownSeconds(),
                version.configHash(),
                version.createdBy(),
                version.createdAt(),
                version.approvedBy(),
                version.approvedAt(),
                recipe.live(),
                recipe.liveVersionId(),
                recipe.liveEpoch(),
                recipe.notLiveReason(),
                deadbandEvaluator.evaluate(recipe.siteId(), recipe.lineId(), version.condition()));
    }

    private Recipe requireRecipe(UUID recipeId) {
        return recipeRepository.findRecipe(recipeId).orElseThrow(this::notFoundRecipe);
    }

    private void requireScope(String siteId, String lineId) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank()) {
            throw new RecipeException(
                    RecipeErrorCode.VALIDATION_FAILED,
                    "siteId and lineId are required",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    private RecipeException notFoundRecipe() {
        return notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found");
    }

    private static RecipeException notFound(String code, String message) {
        return new RecipeException(code, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException conflict(String code, String message) {
        return new RecipeException(code, message, HttpStatus.CONFLICT);
    }

    private static RecipeException unprocessable(String code, String message) {
        return new RecipeException(code, message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}

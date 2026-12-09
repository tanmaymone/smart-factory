package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.service.RulePromotionProofService.RuleProofSnapshot;
import com.factory.central.recipe.web.dto.RulePromoteDtos.RulePromoteRequest;
import com.factory.central.recipe.web.dto.RulePromoteDtos.RulePromoteResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RecipeRulePromoteService {

    public static final String QUICK_CODE = "QUICK";
    public static final String QUICK_DESCRIPTION = "system:quick-rules";

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeBacktestService backtestService;
    private final RulePromotionProofService proofService;
    private final RecipeIdGenerator idGenerator;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public RecipeRulePromoteService(
            RecipeJdbcRepository recipeRepository,
            RecipeRuleJdbcRepository ruleRepository,
            RecipeBacktestService backtestService,
            RulePromotionProofService proofService,
            RecipeIdGenerator idGenerator,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.recipeRepository = recipeRepository;
        this.ruleRepository = ruleRepository;
        this.backtestService = backtestService;
        this.proofService = proofService;
        this.idGenerator = idGenerator;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public RulePromoteResponse promote(UUID versionId, UUID ruleId, RulePromoteRequest request, String actorId) {
        RecipeVersion sourceVersion = recipeRepository
                .findVersion(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (sourceVersion.status() == RecipeVersionStatus.ARCHIVED) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_IMMUTABLE, "Archived version cannot be promoted");
        }
        RecipeRule sourceRule = ruleRepository
                .findByIdAndVersion(ruleId, versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RULE_NOT_FOUND, "Rule not found"));
        Recipe recipe = recipeRepository
                .findRecipe(sourceVersion.recipeId())
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found"));
        RuleProofSnapshot snapshot = proofService.snapshotOf(sourceRule);

        boolean proved = false;
        if (request.backtestBatchRunId() != null) {
            backtestService.runBacktest(versionId, request.backtestBatchRunId());
            proved = true;
        }
        if (!proved && request.usePriorApprovedWrites()) {
            if (!proofService.hasPriorApprovedWrite(recipe.id(), snapshot)) {
                throw conflict(RecipeErrorCode.PROOF_STEP_REQUIRED, "Promotion requires backtest or prior ACKED write");
            }
            proved = true;
        }
        if (!proved) {
            throw conflict(RecipeErrorCode.PROOF_STEP_REQUIRED, "Promotion requires backtest or prior ACKED write");
        }

        return transactionTemplate.execute(status -> {
            recipeRepository.lockRecipeForUpdate(recipe.id()).orElseThrow();
            RecipeVersion lockedVersion = recipeRepository
                    .lockVersionForUpdate(versionId)
                    .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
            if (lockedVersion.status() == RecipeVersionStatus.ARCHIVED) {
                throw conflict(RecipeErrorCode.RECIPE_VERSION_IMMUTABLE, "Archived version cannot be promoted");
            }
            RecipeRule lockedRule = ruleRepository
                    .findByIdAndVersion(ruleId, versionId)
                    .orElseThrow(() -> notFound(RecipeErrorCode.RULE_NOT_FOUND, "Rule not found"));
            RuleProofSnapshot lockedSnap = proofService.snapshotOf(lockedRule);
            if (!proofService.snapshotsEqual(snapshot, lockedSnap)) {
                throw conflict(
                        RecipeErrorCode.RECIPE_RULE_CONCURRENT_MODIFICATION,
                        "Rule changed since proof step; re-run backtest or proof");
            }
            assertQuickDraftInvariant(recipe, lockedVersion, actorId);

            UUID targetVersionId = lockedVersion.id();
            UUID targetRuleId = lockedRule.id();
            if (lockedVersion.status() == RecipeVersionStatus.APPROVED
                    || !actorId.equals(lockedVersion.createdBy())) {
                RecipeVersion draft = cloneToNewDraft(recipe, lockedVersion, actorId);
                targetVersionId = draft.id();
                targetRuleId = ruleRepository.listByVersion(targetVersionId).stream()
                        .filter(r -> r.ruleKey().equals(lockedRule.ruleKey()))
                        .findFirst()
                        .map(RecipeRule::id)
                        .orElseThrow(() -> notFound(RecipeErrorCode.RULE_NOT_FOUND, "Cloned rule not found"));
            }

            RecipeRule autoRule = applyAutoCaps(
                    ruleRepository.findByIdAndVersion(targetRuleId, targetVersionId).orElseThrow(),
                    request,
                    actorId);
            ruleRepository.update(autoRule);

            List<String> summary = safetySummary(request);
            return new RulePromoteResponse(
                    versionId,
                    targetVersionId,
                    RecipeVersionStatus.DRAFT.name(),
                    targetRuleId,
                    autoRule.ruleKey(),
                    RuleExecutionMode.AUTO_COMMAND,
                    summary);
        });
    }

    private void assertQuickDraftInvariant(Recipe recipe, RecipeVersion sourceVersion, String actorId) {
        if (!QUICK_CODE.equals(recipe.code()) || !QUICK_DESCRIPTION.equals(recipe.description())) {
            return;
        }
        List<RecipeVersion> drafts = recipeRepository.listDraftVersionsForRecipe(recipe.id());
        for (RecipeVersion draft : drafts) {
            if (draft.id().equals(sourceVersion.id())) {
                continue;
            }
            throw conflict(RecipeErrorCode.QUICK_RULE_DRAFT_PENDING, "Another Quick Rule draft is open");
        }
        if (sourceVersion.status() == RecipeVersionStatus.APPROVED) {
            for (RecipeVersion draft : drafts) {
                if (!draft.createdBy().equals(actorId)) {
                    throw conflict(RecipeErrorCode.QUICK_RULE_DRAFT_PENDING, "Another Quick Rule draft is open");
                }
            }
        }
    }

    private RecipeVersion cloneToNewDraft(Recipe recipe, RecipeVersion source, String actorId) {
        int versionNumber = recipeRepository.nextVersionNumber(recipe.id());
        UUID versionId = idGenerator.newId();
        Instant now = clock.instant();
        RecipeVersion draft = new RecipeVersion(
                versionId,
                recipe.id(),
                versionNumber,
                RecipeVersionStatus.DRAFT,
                source.productFamily(),
                source.cqa(),
                source.failureModes(),
                null,
                actorId,
                now,
                null,
                null);
        recipeRepository.insertVersion(draft);
        Map<UUID, UUID> phaseMap = new HashMap<>();
        for (RecipePhase phase : recipeRepository.listPhases(source.id())) {
            UUID newPhaseId = idGenerator.newId();
            phaseMap.put(phase.id(), newPhaseId);
            recipeRepository.insertPhase(clonePhase(versionId, phase, newPhaseId));
        }
        for (RecipeRule rule : ruleRepository.listByVersion(source.id())) {
            UUID mappedPhase = rule.phaseId() == null ? null : phaseMap.get(rule.phaseId());
            ruleRepository.insert(new RecipeRule(
                    idGenerator.newId(),
                    versionId,
                    mappedPhase,
                    rule.ruleKey(),
                    rule.name(),
                    rule.priority(),
                    rule.executionMode(),
                    rule.condition(),
                    rule.action(),
                    rule.dwellSeconds(),
                    rule.cooldownSeconds(),
                    rule.maxDeltaPerCommand(),
                    rule.maxAutoCommandsPerHour(),
                    rule.maxAutoCommandsPerBatch(),
                    rule.ownerActorId(),
                    rule.enabled()));
        }
        return draft;
    }

    private static RecipePhase clonePhase(UUID versionId, RecipePhase phase, UUID newPhaseId) {
        return new RecipePhase(
                newPhaseId,
                versionId,
                phase.sequenceOrder(),
                phase.phaseCode(),
                phase.name(),
                phase.phaseObjective(),
                phase.entryCriteria(),
                phase.exitCriteria(),
                phase.targetDurationSec(),
                phase.maxDurationSec(),
                phase.targetSetpoints(),
                phase.allowedManipulatedTags());
    }

    private static RecipeRule applyAutoCaps(RecipeRule rule, RulePromoteRequest request, String actorId) {
        int cooldown = request.cooldownSeconds() == null ? rule.cooldownSeconds() : request.cooldownSeconds();
        return new RecipeRule(
                rule.id(),
                rule.recipeVersionId(),
                rule.phaseId(),
                rule.ruleKey(),
                rule.name(),
                rule.priority(),
                RuleExecutionMode.AUTO_COMMAND,
                rule.condition(),
                rule.action(),
                rule.dwellSeconds(),
                cooldown,
                request.maxDeltaPerCommand(),
                request.maxAutoCommandsPerHour(),
                request.maxAutoCommandsPerBatch(),
                actorId,
                rule.enabled());
    }

    private static List<String> safetySummary(RulePromoteRequest request) {
        int cooldown = request.cooldownSeconds() == null ? 0 : request.cooldownSeconds();
        return List.of(
                "Max change per write: " + request.maxDeltaPerCommand(),
                "Max auto-writes per hour: " + request.maxAutoCommandsPerHour(),
                "Max auto-writes per batch: " + request.maxAutoCommandsPerBatch(),
                "Wait before repeating: " + cooldown + " sec",
                "A different admin must approve this draft.");
    }

    private static RecipeException notFound(String code, String message) {
        return new RecipeException(code, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException conflict(String code, String message) {
        return new RecipeException(code, message, HttpStatus.CONFLICT);
    }
}
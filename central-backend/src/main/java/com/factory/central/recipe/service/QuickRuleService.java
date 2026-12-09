package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeProperties;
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
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleRequest;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleResponse;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuickRuleService {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final RecipeIdGenerator idGenerator;
    private final RecipeProperties properties;
    private final Clock clock;

    public QuickRuleService(
            RecipeJdbcRepository recipeRepository,
            RecipeRuleJdbcRepository ruleRepository,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            RecipeIdGenerator idGenerator,
            RecipeProperties properties,
            Clock clock) {
        this.recipeRepository = recipeRepository;
        this.ruleRepository = ruleRepository;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public QuickRuleResponse create(QuickRuleRequest request, String actorId) {
        validateBeforeLock(request);
        Recipe recipe = ensureQuickRecipe(request, actorId);
        RecipeVersion draft = resolveDraftVersion(recipe, actorId);
        RecipePhase runPhase = ensureRunPhase(draft.id(), request.targetTagCode());
        RuleCondition condition = QuickRuleAstBuilder.buildCondition(
                request.sensorTagCode().trim(), request.condition(), request.safety());
        RuleAction action = QuickRuleAstBuilder.buildAction(
                request.targetTagCode().trim(),
                request.targetValue(),
                properties.getRule().getDefaultProposalTtlSeconds());
        int cooldown = request.safety() != null && request.safety().cooldownSeconds() != null
                ? request.safety().cooldownSeconds()
                : 60;
        String ruleKey = "qr-" + request.sensorTagCode().trim() + "-" + idGenerator.newId();
        RecipeRule rule = new RecipeRule(
                idGenerator.newId(),
                draft.id(),
                runPhase.id(),
                ruleKey,
                "Quick rule " + ruleKey,
                100,
                request.startingMode(),
                condition,
                action,
                request.condition().dwellSeconds(),
                cooldown,
                null,
                null,
                null,
                actorId,
                true);
        ruleRepository.insert(rule);
        return new QuickRuleResponse(
                recipe.id(),
                draft.id(),
                draft.status().name(),
                runPhase.id(),
                rule.id(),
                ruleKey,
                request.startingMode(),
                draft.status() == RecipeVersionStatus.DRAFT);
    }

    private void validateBeforeLock(QuickRuleRequest request) {
        RuleExecutionMode mode = request.startingMode();
        if (mode != RuleExecutionMode.SHADOW && mode != RuleExecutionMode.PROPOSE_COMMAND) {
            throw unprocessable(RecipeErrorCode.AUTO_MODE_REQUIRES_PROMOTION, "Quick rules start in Test Only or Ask Before Writing");
        }
        if (scopeLookup.findLine(request.siteId(), request.lineId()).isEmpty()) {
            throw notFound(RecipeErrorCode.LINE_NOT_FOUND, "Line not found");
        }
        QuickRuleAstBuilder.validateCondition(request.condition(), request.safety());
        if (!livenessService.isLive(request.siteId(), request.lineId(), request.sensorTagCode().trim())) {
            throw unprocessable(RecipeErrorCode.TAG_NOT_ACTIVE, "Sensor tag is not ACTIVE");
        }
        LineTagInfo target = scopeLookup
                .findLineTagByCode(request.siteId(), request.lineId(), request.targetTagCode().trim())
                .orElseThrow(() -> notFound(RecipeErrorCode.TAG_NOT_FOUND, "Target tag not found"));
        if (!livenessService.isLive(request.siteId(), request.lineId(), target.tagCode())) {
            throw unprocessable(RecipeErrorCode.TAG_NOT_ACTIVE, "Target tag is not ACTIVE");
        }
        if (!target.writable() || (!"FLOAT".equalsIgnoreCase(target.dataType()) && !"INT".equalsIgnoreCase(target.dataType()))) {
            throw unprocessable(RecipeErrorCode.QUICK_RULE_TARGET_NOT_WRITABLE, "Target tag is not writable numeric");
        }
    }

    private Recipe ensureQuickRecipe(QuickRuleRequest request, String actorId) {
        Instant now = clock.instant();
        Recipe shell = new Recipe(
                idGenerator.newId(),
                request.siteId().trim(),
                request.lineId().trim(),
                RecipeRulePromoteService.QUICK_CODE,
                "Quick rules",
                RecipeRulePromoteService.QUICK_DESCRIPTION,
                actorId,
                now);
        recipeRepository.insertRecipeOnConflictDoNothing(shell);
        Recipe locked = recipeRepository
                .lockRecipeForUpdateBySiteLineCode(request.siteId(), request.lineId(), RecipeRulePromoteService.QUICK_CODE)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Quick recipe not found"));
        if (!RecipeRulePromoteService.QUICK_DESCRIPTION.equals(locked.description())) {
            throw conflict(RecipeErrorCode.QUICK_RULE_CODE_TAKEN, "QUICK recipe code already used");
        }
        return locked;
    }

    private RecipeVersion resolveDraftVersion(Recipe recipe, String actorId) {
        List<RecipeVersion> lockedDrafts = recipeRepository.lockAllDraftVersionsForRecipeForUpdate(recipe.id());
        for (RecipeVersion draft : lockedDrafts) {
            if (actorId.equals(draft.createdBy())) {
                return draft;
            }
        }
        if (!lockedDrafts.isEmpty()) {
            throw conflict(RecipeErrorCode.QUICK_RULE_DRAFT_PENDING, "Another admin owns the Quick Rule draft");
        }
        recipeRepository.lockLatestVersionForRecipeForUpdate(recipe.id());
        List<RecipeVersion> versions = recipeRepository.listVersions(recipe.id());
        RecipeVersion latest = versions.isEmpty() ? null : versions.getFirst();
        if (latest != null && latest.status() == RecipeVersionStatus.APPROVED) {
            return cloneApprovedToDraft(recipe, latest, actorId);
        }
        if (latest != null && latest.status() == RecipeVersionStatus.DRAFT && actorId.equals(latest.createdBy())) {
            recipeRepository.lockVersionForUpdate(latest.id());
            return latest;
        }
        if (latest != null && latest.status() == RecipeVersionStatus.ARCHIVED) {
            RecipeVersion lastApproved = versions.stream()
                    .filter(v -> v.status() == RecipeVersionStatus.APPROVED)
                    .findFirst()
                    .orElse(null);
            if (lastApproved != null) {
                return cloneApprovedToDraft(recipe, lastApproved, actorId);
            }
        }
        return createFreshDraft(recipe, actorId);
    }

    private RecipeVersion createFreshDraft(Recipe recipe, String actorId) {
        UUID versionId = idGenerator.newId();
        RecipeVersion draft = new RecipeVersion(
                versionId,
                recipe.id(),
                recipeRepository.nextVersionNumber(recipe.id()),
                RecipeVersionStatus.DRAFT,
                null,
                List.of(),
                List.of(),
                null,
                actorId,
                clock.instant(),
                null,
                null);
        recipeRepository.insertVersion(draft);
        return draft;
    }

    private RecipeVersion cloneApprovedToDraft(Recipe recipe, RecipeVersion source, String actorId) {
        int versionNumber = recipeRepository.nextVersionNumber(recipe.id());
        UUID versionId = idGenerator.newId();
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
                clock.instant(),
                null,
                null);
        recipeRepository.insertVersion(draft);
        java.util.Map<UUID, UUID> phaseMap = new java.util.HashMap<>();
        for (RecipePhase phase : recipeRepository.listPhases(source.id())) {
            UUID newPhaseId = idGenerator.newId();
            phaseMap.put(phase.id(), newPhaseId);
            recipeRepository.insertPhase(new RecipePhase(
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
                    phase.allowedManipulatedTags()));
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

    private RecipePhase ensureRunPhase(UUID versionId, String targetTagCode) {
        List<RecipePhase> phases = recipeRepository.listPhases(versionId);
        RecipePhase run = phases.stream()
                .filter(p -> "RUN".equals(p.phaseCode()))
                .findFirst()
                .orElse(null);
        if (run == null) {
            UUID phaseId = idGenerator.newId();
            run = new RecipePhase(
                    phaseId,
                    versionId,
                    1,
                    "RUN",
                    "Run",
                    null,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    List.of(targetTagCode.trim()));
            recipeRepository.insertPhase(run);
            return run;
        }
        Set<String> tags = new LinkedHashSet<>(run.allowedManipulatedTags() == null ? List.of() : run.allowedManipulatedTags());
        tags.add(targetTagCode.trim());
        RecipePhase updated = new RecipePhase(
                run.id(),
                run.recipeVersionId(),
                run.sequenceOrder(),
                run.phaseCode(),
                run.name(),
                run.phaseObjective(),
                run.entryCriteria(),
                run.exitCriteria(),
                run.targetDurationSec(),
                run.maxDurationSec(),
                run.targetSetpoints(),
                new ArrayList<>(tags));
        recipeRepository.updatePhase(updated);
        return updated;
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
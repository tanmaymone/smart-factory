package com.factory.central.recipe.service;

import com.factory.central.access.ActorLookup;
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
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.web.dto.RecipeRuleDtos.RecipeRuleRequest;
import com.factory.central.recipe.web.dto.RecipeRuleDtos.RecipeRuleResponse;
import com.factory.central.registry.RegistryScopeLookup;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeRuleService {

    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RegistryScopeLookup scopeLookup;
    private final ActorLookup actorLookup;
    private final RuleAstValidator astValidator;
    private final RecipeIdGenerator idGenerator;
    private final RecipeProperties properties;
    private final RulePromotionProofService proofService;

    public RecipeRuleService(
            RecipeRuleJdbcRepository ruleRepository,
            RecipeJdbcRepository recipeRepository,
            RegistryScopeLookup scopeLookup,
            ActorLookup actorLookup,
            RuleAstValidator astValidator,
            RecipeIdGenerator idGenerator,
            RecipeProperties properties,
            RulePromotionProofService proofService) {
        this.ruleRepository = ruleRepository;
        this.recipeRepository = recipeRepository;
        this.scopeLookup = scopeLookup;
        this.actorLookup = actorLookup;
        this.astValidator = astValidator;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.proofService = proofService;
    }

    @Transactional(readOnly = true)
    public List<RecipeRuleResponse> listRules(UUID versionId) {
        RecipeVersion version = requireVersion(versionId);
        List<RecipeRule> rules = ruleRepository.listByVersion(versionId);
        var flags = proofService.priorApprovedFlagsForVersion(version.recipeId(), rules);
        return rules.stream()
                .map(rule -> toResponse(rule, flags.getOrDefault(rule.id(), false)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RecipeRule> listRuleEntities(UUID versionId) {
        requireVersion(versionId);
        return ruleRepository.listByVersion(versionId);
    }

    @Transactional(readOnly = true)
    public RecipeRuleResponse getRule(UUID versionId, UUID ruleId) {
        RecipeRule rule = requireRuleInVersion(versionId, ruleId);
        return toResponse(rule, proofService.hasPriorApprovedWrite(
                requireVersion(versionId).recipeId(), proofService.snapshotOf(rule)));
    }

    @Transactional
    public RecipeRuleResponse createRule(UUID versionId, RecipeRuleRequest request) {
        RecipeVersion version = lockDraftVersion(versionId);
        Recipe recipe = requireRecipe(version.recipeId());
        validateRuleLimit(versionId);
        RecipePhase phase = resolvePhase(versionId, request.phaseId());
        validateRule(request, recipe, phase);
        RecipeRule rule = toEntity(versionId, idGenerator.newId(), request);
        try {
            ruleRepository.insert(rule);
        } catch (DataIntegrityViolationException ex) {
            throw conflict(RecipeErrorCode.RULE_KEY_EXISTS, "Rule key already exists for version");
        }
        return toResponse(rule, false);
    }

    @Transactional
    public RecipeRuleResponse updateRule(UUID versionId, UUID ruleId, RecipeRuleRequest request) {
        lockDraftVersion(versionId);
        requireRuleInVersion(versionId, ruleId);
        RecipeVersion version = requireVersion(versionId);
        Recipe recipe = requireRecipe(version.recipeId());
        RecipePhase phase = resolvePhase(versionId, request.phaseId());
        validateRule(request, recipe, phase);
        RecipeRule rule = toEntity(versionId, ruleId, request);
        ruleRepository.update(rule);
        return toResponse(rule, proofService.hasPriorApprovedWrite(
                requireVersion(versionId).recipeId(), proofService.snapshotOf(rule)));
    }

    @Transactional
    public void deleteRule(UUID versionId, UUID ruleId) {
        lockDraftVersion(versionId);
        if (ruleRepository.delete(ruleId, versionId) == 0) {
            throw notFound(RecipeErrorCode.RULE_NOT_FOUND, "Rule not found");
        }
    }

    @Transactional
    public void cloneRulesToVersion(UUID sourceVersionId, UUID targetVersionId, Map<UUID, UUID> phaseIdMap) {
        for (RecipeRule rule : ruleRepository.listByVersion(sourceVersionId)) {
            UUID mappedPhase = rule.phaseId() == null ? null : phaseIdMap.get(rule.phaseId());
            RecipeRule cloned = new RecipeRule(
                    idGenerator.newId(),
                    targetVersionId,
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
                    rule.enabled());
            ruleRepository.insert(cloned);
        }
    }

    @Transactional(readOnly = true)
    public List<RecipeRule> listEnabledRules(UUID versionId) {
        return ruleRepository.listEnabledForVersion(versionId);
    }

    public void assertPhaseNotReferenced(UUID phaseId) {
        if (ruleRepository.phaseReferenced(phaseId)) {
            throw conflict(RecipeErrorCode.PHASE_REFERENCED_BY_RULES, "Phase referenced by recipe rules");
        }
    }

    public void validateRulesForApproval(Recipe recipe, UUID versionId) {
        List<RecipePhase> phases = recipeRepository.listPhases(versionId);
        for (RecipeRule rule : ruleRepository.listByVersion(versionId)) {
            RecipePhase phase = rule.phaseId() == null
                    ? null
                    : phases.stream()
                            .filter(p -> p.id().equals(rule.phaseId()))
                            .findFirst()
                            .orElse(null);
            if (rule.phaseId() != null && phase == null) {
                throw unprocessable(RecipeErrorCode.INVALID_RULE_AST, "Rule references missing phase");
            }
            validateRuleTagsInCondition(rule.condition(), recipe.siteId(), recipe.lineId());
            astValidator.validateAction(
                    rule.executionMode(),
                    rule.action(),
                    recipe.siteId(),
                    recipe.lineId(),
                    scopeLookup,
                    phase == null ? List.of() : phase.allowedManipulatedTags());
            astValidator.validateAutoLimits(
                    rule.maxDeltaPerCommand(),
                    rule.maxAutoCommandsPerHour(),
                    rule.maxAutoCommandsPerBatch(),
                    rule.executionMode());
            requireEnabledOwner(rule.ownerActorId());
        }
    }

    private void validateRule(RecipeRuleRequest request, Recipe recipe, RecipePhase phase) {
        if (request.ownerActorId() == null || request.ownerActorId().isBlank()) {
            throw unprocessable(RecipeErrorCode.RULE_OWNER_REQUIRED, "ownerActorId required");
        }
        requireEnabledOwner(request.ownerActorId());
        astValidator.validateCondition(request.condition());
        validateRuleTagsInCondition(request.condition(), recipe.siteId(), recipe.lineId());
        astValidator.validateAction(
                request.executionMode(),
                request.action(),
                recipe.siteId(),
                recipe.lineId(),
                scopeLookup,
                phase == null ? List.of() : phase.allowedManipulatedTags());
        astValidator.validateAutoLimits(
                request.maxDeltaPerCommand(),
                request.maxAutoCommandsPerHour(),
                request.maxAutoCommandsPerBatch(),
                request.executionMode());
    }

    private void validateRuleTagsInCondition(RuleCondition condition, String siteId, String lineId) {
        List<String> tags = astValidator.referencedTagCodes(condition);
        List<com.factory.central.recipe.domain.RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        for (String tagCode : tags) {
            if (scopeLookup.findLineTagByCode(siteId, lineId, tagCode).isEmpty()) {
                fields.add(new com.factory.central.recipe.domain.RecipeErrorResponse.FieldErrorDetail(
                        "condition.tagCode", "Tag " + tagCode + " not found"));
            }
        }
        if (!fields.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.RULE_TAG_NOT_FOUND,
                    "Rule references unknown tag",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    fields);
        }
    }

    private void requireEnabledOwner(String ownerActorId) {
        var actor = actorLookup.findByActorId(ownerActorId.trim());
        if (actor.isEmpty() || !actor.get().enabled()) {
            throw unprocessable(RecipeErrorCode.RULE_OWNER_NOT_FOUND, "Rule owner not found or disabled");
        }
    }

    private void validateRuleLimit(UUID versionId) {
        if (ruleRepository.countByVersion(versionId) >= properties.getRule().getMaxRulesPerVersion()) {
            throw unprocessable(RecipeErrorCode.RULE_LIMIT_EXCEEDED, "Rule limit exceeded for version");
        }
    }

    private RecipePhase resolvePhase(UUID versionId, UUID phaseId) {
        if (phaseId == null) {
            return null;
        }
        return recipeRepository
                .findPhase(phaseId)
                .filter(p -> p.recipeVersionId().equals(versionId))
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_PHASE_NOT_FOUND, "Phase not found"));
    }

    private RecipeRule toEntity(UUID versionId, UUID ruleId, RecipeRuleRequest request) {
        return new RecipeRule(
                ruleId,
                versionId,
                request.phaseId(),
                request.ruleKey().trim(),
                request.name().trim(),
                request.priority(),
                request.executionMode(),
                request.condition(),
                request.action(),
                request.dwellSeconds(),
                request.cooldownSeconds(),
                request.maxDeltaPerCommand(),
                request.maxAutoCommandsPerHour(),
                request.maxAutoCommandsPerBatch(),
                request.ownerActorId().trim(),
                request.enabled());
    }

    private RecipeRule requireRuleInVersion(UUID versionId, UUID ruleId) {
        return ruleRepository
                .findByIdAndVersion(ruleId, versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RULE_NOT_FOUND, "Rule not found"));
    }

    private RecipeVersion lockDraftVersion(UUID versionId) {
        RecipeVersion locked = recipeRepository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (locked.status() != RecipeVersionStatus.DRAFT) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_IMMUTABLE, "Only DRAFT versions are mutable");
        }
        return locked;
    }

    private RecipeVersion requireVersion(UUID versionId) {
        return recipeRepository
                .findVersion(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
    }

    private Recipe requireRecipe(UUID recipeId) {
        return recipeRepository
                .findRecipe(recipeId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found"));
    }

    private RecipeRuleResponse toResponse(RecipeRule rule, boolean priorApprovedWriteAvailable) {
        String phaseCode = null;
        if (rule.phaseId() != null) {
            phaseCode = recipeRepository.findPhase(rule.phaseId()).map(RecipePhase::phaseCode).orElse(null);
        }
        return new RecipeRuleResponse(
                rule.id(),
                rule.recipeVersionId(),
                rule.phaseId(),
                phaseCode,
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
                rule.enabled(),
                priorApprovedWriteAvailable);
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
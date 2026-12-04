package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.domain.CqaSpec;
import com.factory.central.recipe.domain.FailureModeSpec;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.signal.DeadbandCompatibilityEvaluator;
import com.factory.central.recipe.web.dto.RecipeDtos.SignalCompatibilityWarningDto;
import com.factory.central.recipe.web.dto.RecipeDtos;
import com.factory.central.recipe.web.dto.RecipeDtos.CqaDto;
import com.factory.central.recipe.web.dto.RecipeDtos.FailureModeDto;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipePhaseRequest;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipePhaseResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionDetailResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionSummaryResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.TargetSetpointDto;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeService {

    private final RecipeJdbcRepository repository;
    private final RegistryScopeLookup scopeLookup;
    private final RecipeVersionCanonicalHash canonicalHash;
    private final RecipeIdGenerator idGenerator;
    private final DeadbandCompatibilityEvaluator signalCompatibility;
    private final RecipeRuleService ruleService;
    private final Clock clock;

    public RecipeService(
            RecipeJdbcRepository repository,
            RegistryScopeLookup scopeLookup,
            RecipeVersionCanonicalHash canonicalHash,
            RecipeIdGenerator idGenerator,
            DeadbandCompatibilityEvaluator signalCompatibility,
            RecipeRuleService ruleService,
            Clock clock) {
        this.repository = repository;
        this.scopeLookup = scopeLookup;
        this.canonicalHash = canonicalHash;
        this.idGenerator = idGenerator;
        this.signalCompatibility = signalCompatibility;
        this.ruleService = ruleService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RecipeResponse> listRecipes(String siteId, String lineId) {
        if (lineId != null && !lineId.isBlank() && (siteId == null || siteId.isBlank())) {
            throw new RecipeException(
                    RecipeErrorCode.VALIDATION_FAILED, "siteId required when lineId is set", HttpStatus.BAD_REQUEST);
        }
        return repository.listRecipes(siteId, lineId).stream().map(this::toRecipeResponse).toList();
    }

    @Transactional
    public RecipeResponse createRecipe(RecipeDtos.RecipeCreateRequest request, String actorId) {
        if (scopeLookup.findLine(request.siteId(), request.lineId()).isEmpty()) {
            throw new RecipeException(RecipeErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND);
        }
        Instant now = clock.instant();
        Recipe recipe = new Recipe(
                idGenerator.newId(),
                request.siteId().trim(),
                request.lineId().trim(),
                request.code().trim(),
                request.name().trim(),
                request.description(),
                actorId,
                now);
        try {
            repository.insertRecipe(recipe);
        } catch (DataIntegrityViolationException ex) {
            throw conflict(RecipeErrorCode.RECIPE_CODE_EXISTS, "Recipe code already exists for site/line");
        }
        return toRecipeResponse(recipe);
    }

    @Transactional(readOnly = true)
    public RecipeResponse getRecipe(UUID recipeId) {
        Recipe recipe = requireRecipe(recipeId);
        return toRecipeResponse(recipe);
    }

    @Transactional
    public RecipeResponse updateRecipe(UUID recipeId, RecipeDtos.RecipeUpdateRequest request) {
        requireRecipe(recipeId);
        repository.updateRecipeMeta(recipeId, request.name().trim(), request.description());
        return getRecipe(recipeId);
    }

    @Transactional(readOnly = true)
    public List<RecipeVersionSummaryResponse> listVersions(UUID recipeId) {
        requireRecipe(recipeId);
        return repository.listVersions(recipeId).stream().map(RecipeService::toVersionSummary).toList();
    }

    @Transactional
    public RecipeVersionDetailResponse createVersion(UUID recipeId, RecipeDtos.RecipeVersionCreateRequest request, String actorId) {
        Recipe recipe = repository
                .lockRecipeForUpdate(recipeId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found"));
        int versionNumber = repository.nextVersionNumber(recipeId);
        RecipeVersion seed = resolveSeedVersion(recipeId, request);
        UUID versionId = idGenerator.newId();
        RecipeVersion version = new RecipeVersion(
                versionId,
                recipeId,
                versionNumber,
                RecipeVersionStatus.DRAFT,
                firstNonBlank(request.productFamily(), seed == null ? null : seed.productFamily()),
                request.cqa() == null ? (seed == null ? List.of() : seed.cqa()) : toCqa(request.cqa()),
                request.failureModes() == null
                        ? (seed == null ? List.of() : seed.failureModes())
                        : toFailureModes(request.failureModes()),
                null,
                actorId,
                clock.instant(),
                null,
                null);
        repository.insertVersion(version);
        if (seed != null) {
            java.util.Map<UUID, UUID> phaseMap = new java.util.HashMap<>();
            for (RecipePhase phase : repository.listPhases(seed.id())) {
                UUID newPhaseId = idGenerator.newId();
                phaseMap.put(phase.id(), newPhaseId);
                repository.insertPhase(clonePhase(versionId, phase, newPhaseId));
            }
            ruleService.cloneRulesToVersion(seed.id(), versionId, phaseMap);
        }
        return getVersion(versionId);
    }

    @Transactional(readOnly = true)
    public RecipeVersionDetailResponse getVersion(UUID versionId) {
        RecipeVersion version = requireVersion(versionId);
        Recipe recipe = requireRecipe(version.recipeId());
        List<RecipePhase> phaseEntities = repository.listPhases(versionId);
        List<RecipePhaseResponse> phases = phaseEntities.stream().map(RecipeService::toPhaseResponse).toList();
        var rules = ruleService.listRules(versionId);
        List<RecipeRule> ruleEntities = ruleService.listRuleEntities(versionId);
        List<SignalCompatibilityWarningDto> signalWarnings =
                signalWarnings(recipe.siteId(), recipe.lineId(), phaseEntities, ruleEntities);
        return new RecipeVersionDetailResponse(
                version.id(),
                version.recipeId(),
                recipe.siteId(),
                recipe.lineId(),
                recipe.code(),
                version.versionNumber(),
                version.status(),
                version.productFamily(),
                toCqaDto(version.cqa()),
                toFailureDto(version.failureModes()),
                version.configHash(),
                version.createdBy(),
                version.createdAt(),
                version.approvedBy(),
                version.approvedAt(),
                phases,
                signalWarnings,
                rules);
    }

    private List<SignalCompatibilityWarningDto> signalWarnings(
            String siteId, String lineId, List<RecipePhase> phases, List<RecipeRule> rules) {
        return signalCompatibility.evaluate(siteId, lineId, phases, rules);
    }

    @Transactional
    public RecipeVersionDetailResponse updateVersion(UUID versionId, RecipeDtos.RecipeVersionUpdateRequest request) {
        RecipeVersion locked = lockDraftVersion(versionId);
        RecipeVersion updated = new RecipeVersion(
                locked.id(),
                locked.recipeId(),
                locked.versionNumber(),
                locked.status(),
                request.productFamily(),
                toCqa(request.cqa()),
                toFailureModes(request.failureModes()),
                locked.configHash(),
                locked.createdBy(),
                locked.createdAt(),
                locked.approvedBy(),
                locked.approvedAt());
        repository.updateVersionDraft(updated);
        return getVersion(versionId);
    }

    @Transactional
    public RecipeVersionDetailResponse approveVersion(UUID versionId, String actorId) {
        RecipeVersion locked = repository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (locked.status() != RecipeVersionStatus.DRAFT) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_NOT_DRAFT, "Only DRAFT versions can be approved");
        }
        if (actorId.equals(locked.createdBy())) {
            throw new RecipeException(
                    RecipeErrorCode.SELF_APPROVAL_FORBIDDEN, "Creator cannot approve own version", HttpStatus.FORBIDDEN);
        }
        Recipe recipe = requireRecipe(locked.recipeId());
        List<RecipePhase> phases = repository.listPhases(versionId);
        if (phases.isEmpty()) {
            throw unprocessable(RecipeErrorCode.RECIPE_VERSION_NO_PHASES, "Approved version requires at least one phase");
        }
        validatePhaseTags(recipe.siteId(), recipe.lineId(), phases);
        ruleService.validateRulesForApproval(recipe, versionId);
        List<RecipeRule> rules = ruleService.listEnabledRules(versionId);
        String hash = canonicalHash.compute(recipe, locked, phases, rules);
        Instant approvedAt = clock.instant();
        int updated = repository.approveVersion(versionId, hash, actorId, approvedAt);
        if (updated == 0) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_NOT_DRAFT, "Version is no longer DRAFT");
        }
        return getVersion(versionId);
    }

    @Transactional
    public RecipeVersionDetailResponse archiveVersion(UUID versionId) {
        RecipeVersion locked = repository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (locked.status() == RecipeVersionStatus.ARCHIVED) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_ALREADY_ARCHIVED, "Version already archived");
        }
        repository.archiveVersion(versionId);
        return getVersion(versionId);
    }

    @Transactional
    public RecipePhaseResponse addPhase(UUID versionId, RecipePhaseRequest request) {
        lockDraftVersion(versionId);
        RecipePhase phase = toPhaseEntity(versionId, idGenerator.newId(), request);
        try {
            repository.insertPhase(phase);
        } catch (DataIntegrityViolationException ex) {
            throw mapPhaseConflict(ex);
        }
        return toPhaseResponse(phase);
    }

    @Transactional
    public RecipePhaseResponse updatePhase(UUID versionId, UUID phaseId, RecipePhaseRequest request) {
        lockDraftVersion(versionId);
        RecipePhase existing = repository
                .findPhase(phaseId)
                .filter(p -> p.recipeVersionId().equals(versionId))
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_PHASE_NOT_FOUND, "Recipe phase not found"));
        RecipePhase phase = toPhaseEntity(versionId, existing.id(), request);
        try {
            repository.updatePhase(phase);
        } catch (DataIntegrityViolationException ex) {
            throw mapPhaseConflict(ex);
        }
        return toPhaseResponse(phase);
    }

    @Transactional
    public void deletePhase(UUID versionId, UUID phaseId) {
        lockDraftVersion(versionId);
        if (repository.findPhase(phaseId).filter(p -> p.recipeVersionId().equals(versionId)).isEmpty()) {
            throw notFound(RecipeErrorCode.RECIPE_PHASE_NOT_FOUND, "Recipe phase not found");
        }
        ruleService.assertPhaseNotReferenced(phaseId);
        repository.deletePhase(phaseId);
    }

    @Transactional
    public List<RecipePhaseResponse> replacePhases(UUID versionId, RecipeDtos.RecipePhaseReplaceRequest request) {
        lockDraftVersion(versionId);
        repository.deletePhasesForVersion(versionId);
        List<RecipePhaseResponse> out = new ArrayList<>();
        for (RecipePhaseRequest phaseRequest : request.phases()) {
            RecipePhase phase = toPhaseEntity(versionId, idGenerator.newId(), phaseRequest);
            try {
                repository.insertPhase(phase);
            } catch (DataIntegrityViolationException ex) {
                throw mapPhaseConflict(ex);
            }
            out.add(toPhaseResponse(phase));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<RecipePhaseResponse> listPhases(UUID versionId) {
        requireVersion(versionId);
        return repository.listPhases(versionId).stream().map(RecipeService::toPhaseResponse).toList();
    }

    private RecipeVersion lockDraftVersion(UUID versionId) {
        RecipeVersion locked = repository
                .lockVersionForUpdate(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (locked.status() != RecipeVersionStatus.DRAFT) {
            throw conflict(RecipeErrorCode.RECIPE_VERSION_IMMUTABLE, "Only DRAFT versions are mutable");
        }
        return locked;
    }

    private void validatePhaseTags(String siteId, String lineId, List<RecipePhase> phases) {
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        for (RecipePhase phase : phases) {
            for (String tagCode : phase.allowedManipulatedTags()) {
                LineTagInfo tag = scopeLookup
                        .findLineTagByCode(siteId, lineId, tagCode)
                        .orElse(null);
                if (tag == null || !tag.writable()) {
                    fields.add(new RecipeErrorResponse.FieldErrorDetail(
                            "allowedManipulatedTags", "Tag " + tagCode + " missing or not writable"));
                }
            }
            for (TargetSetpoint setpoint : phase.targetSetpoints()) {
                if (scopeLookup.findLineTagByCode(siteId, lineId, setpoint.tagCode()).isEmpty()) {
                    fields.add(new RecipeErrorResponse.FieldErrorDetail(
                            "targetSetpoints", "Setpoint tag " + setpoint.tagCode() + " not found"));
                }
            }
        }
        if (!fields.isEmpty()) {
            String code = fields.stream().anyMatch(f -> f.field().equals("allowedManipulatedTags"))
                    ? RecipeErrorCode.INVALID_MANIPULATED_TAG
                    : RecipeErrorCode.INVALID_SETPOINT_TAG;
            throw new RecipeException(code, "Phase tag validation failed", HttpStatus.UNPROCESSABLE_ENTITY, fields);
        }
    }

    private RecipeVersion resolveSeedVersion(UUID recipeId, RecipeDtos.RecipeVersionCreateRequest request) {
        if (request.cloneFromVersionId() == null) {
            return null;
        }
        RecipeVersion seed = repository
                .findVersion(request.cloneFromVersionId())
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Clone source version not found"));
        if (!seed.recipeId().equals(recipeId)) {
            throw new RecipeException(
                    RecipeErrorCode.VALIDATION_FAILED, "cloneFromVersionId must belong to recipe", HttpStatus.BAD_REQUEST);
        }
        return seed;
    }

    private Recipe requireRecipe(UUID recipeId) {
        return repository
                .findRecipe(recipeId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found"));
    }

    private RecipeVersion requireVersion(UUID versionId) {
        return repository
                .findVersion(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
    }

    private RecipeResponse toRecipeResponse(Recipe recipe) {
        List<RecipeVersionSummaryResponse> versions =
                repository.listVersions(recipe.id()).stream().map(RecipeService::toVersionSummary).toList();
        return new RecipeResponse(
                recipe.id(),
                recipe.siteId(),
                recipe.lineId(),
                recipe.code(),
                recipe.name(),
                recipe.description(),
                recipe.ownerActorId(),
                recipe.createdAt(),
                versions);
    }

    private static RecipeVersionSummaryResponse toVersionSummary(RecipeVersion version) {
        return new RecipeVersionSummaryResponse(
                version.id(),
                version.recipeId(),
                version.versionNumber(),
                version.status(),
                version.productFamily(),
                version.configHash(),
                version.createdBy(),
                version.createdAt(),
                version.approvedBy(),
                version.approvedAt());
    }

    private static RecipePhase clonePhase(UUID versionId, RecipePhase phase, UUID phaseId) {
        return new RecipePhase(
                phaseId,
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

    private RecipePhase toPhaseEntity(UUID versionId, UUID phaseId, RecipePhaseRequest request) {
        validateDurations(request);
        return new RecipePhase(
                phaseId,
                versionId,
                request.sequenceOrder(),
                request.phaseCode().trim(),
                request.name().trim(),
                request.phaseObjective(),
                request.entryCriteria(),
                request.exitCriteria(),
                request.targetDurationSec(),
                request.maxDurationSec(),
                request.targetSetpoints().stream()
                        .map(s -> new TargetSetpoint(s.tagCode().trim(), s.targetValue(), s.tolerance(), s.unit()))
                        .toList(),
                request.allowedManipulatedTags().stream().map(String::trim).toList());
    }

    private static void validateDurations(RecipePhaseRequest request) {
        if (request.targetDurationSec() != null
                && request.maxDurationSec() != null
                && request.maxDurationSec() < request.targetDurationSec()) {
            throw new RecipeException(
                    RecipeErrorCode.VALIDATION_FAILED,
                    "maxDurationSec must be >= targetDurationSec",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private static RecipePhaseResponse toPhaseResponse(RecipePhase phase) {
        List<TargetSetpointDto> setpoints = phase.targetSetpoints().stream()
                .map(s -> new TargetSetpointDto(s.tagCode(), s.targetValue(), s.tolerance(), s.unit()))
                .toList();
        return new RecipePhaseResponse(
                phase.id(),
                phase.recipeVersionId(),
                phase.sequenceOrder(),
                phase.phaseCode(),
                phase.name(),
                phase.phaseObjective(),
                phase.entryCriteria(),
                phase.exitCriteria(),
                phase.targetDurationSec(),
                phase.maxDurationSec(),
                setpoints,
                phase.allowedManipulatedTags());
    }

    private static List<CqaSpec> toCqa(List<CqaDto> items) {
        return items.stream()
                .map(c -> new CqaSpec(c.metric(), c.unit(), c.targetMin(), c.targetMax(), c.notes()))
                .toList();
    }

    private static List<FailureModeSpec> toFailureModes(List<FailureModeDto> items) {
        return items.stream()
                .map(f -> new FailureModeSpec(f.code(), f.symptom(), f.likelyCause(), f.mitigation()))
                .toList();
    }

    private static List<CqaDto> toCqaDto(List<CqaSpec> items) {
        return items.stream()
                .map(c -> new CqaDto(c.metric(), c.unit(), c.targetMin(), c.targetMax(), c.notes()))
                .toList();
    }

    private static List<FailureModeDto> toFailureDto(List<FailureModeSpec> items) {
        return items.stream()
                .map(f -> new FailureModeDto(f.code(), f.symptom(), f.likelyCause(), f.mitigation()))
                .toList();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return b;
    }

    private static RecipeException mapPhaseConflict(DataIntegrityViolationException ex) {
        String msg = ex.getMostSpecificCause().getMessage();
        if (msg != null && msg.contains("uq_recipe_phase_version_order")) {
            return conflict(RecipeErrorCode.DUPLICATE_PHASE_ORDER, "Duplicate phase sequence order");
        }
        if (msg != null && msg.contains("uq_recipe_phase_version_code")) {
            return conflict(RecipeErrorCode.DUPLICATE_PHASE_CODE, "Duplicate phase code");
        }
        throw ex;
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
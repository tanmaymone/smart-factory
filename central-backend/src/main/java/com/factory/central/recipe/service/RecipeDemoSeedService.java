package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.SignalRole;
import com.factory.central.recipe.domain.TagProcessSemantics;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.TagProcessSemanticsJdbcRepository;
import com.factory.central.recipe.rule.ast.ComparisonOperator;
import com.factory.central.recipe.rule.ast.GroupCondition;
import com.factory.central.recipe.rule.ast.PredicateCondition;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.recipe.rule.ast.TargetCalculationMode;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.web.dto.RecipeDemoDtos.RecipeDemoSeedResponse;
import com.factory.central.recipe.web.dto.RecipeDemoDtos.RecipeDemoStatusResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipePhaseRequest;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionCreateRequest;
import com.factory.central.recipe.web.dto.RecipeDtos.TargetSetpointDto;
import com.factory.central.recipe.web.dto.RecipeRuleDtos;
import com.factory.central.recipe.web.dto.RecipeRuleDtos.RecipeRuleRequest;
import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeDemoSeedService {

    static final String PRESET_CODE = "COMMISSIONING";
    private static final String PHASE_CODE = "RUN";
    private static final List<String> RULE_KEYS = List.of("commission-shadow", "commission-alert", "commission-propose");

    private final RecipeProperties properties;
    private final RecipeJdbcRepository repository;
    private final RecipeService recipeService;
    private final RecipeRuleService ruleService;
    private final ActiveTagLookup activeTagLookup;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final TagProcessSemanticsJdbcRepository semanticsRepository;
    private final RecipeIdGenerator idGenerator;
    private final Clock clock;

    public RecipeDemoSeedService(
            RecipeProperties properties,
            RecipeJdbcRepository repository,
            RecipeService recipeService,
            RecipeRuleService ruleService,
            ActiveTagLookup activeTagLookup,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            TagProcessSemanticsJdbcRepository semanticsRepository,
            RecipeIdGenerator idGenerator,
            Clock clock) {
        this.properties = properties;
        this.repository = repository;
        this.recipeService = recipeService;
        this.ruleService = ruleService;
        this.activeTagLookup = activeTagLookup;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.semanticsRepository = semanticsRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RecipeDemoStatusResponse status() {
        return new RecipeDemoStatusResponse(properties.isDemoSeedEnabled());
    }

    @Transactional
    public SeedOutcome seed(String siteId, String lineId, String actorId) {
        assertSeedEnabled();
        String site = siteId.trim();
        String line = lineId.trim();
        if (scopeLookup.findLine(site, line).isEmpty()) {
            throw new RecipeException(RecipeErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND);
        }
        if (!livenessService.isLineLive(site, line)) {
            throw new RecipeException(RecipeErrorCode.LINE_NOT_ACTIVE, "Line is not ACTIVE", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        TagPair tags = pickTags(site, line);
        boolean recipeInserted = ensurePresetRecipe(site, line, actorId);
        Recipe recipe = repository
                .lockRecipeForUpdateBySiteLineCode(site, line, PRESET_CODE)
                .orElseThrow(() -> new IllegalStateException("COMMISSIONING recipe missing after ensure"));

        boolean seeded = recipeInserted;
        UUID versionId;
        Optional<RecipeVersion> draft = repository.lockFirstDraftVersionForRecipeForUpdate(recipe.id());
        if (draft.isPresent()) {
            versionId = draft.get().id();
        } else {
            versionId = recipeService
                    .createVersion(
                            recipe.id(),
                            new RecipeVersionCreateRequest("commissioning", List.of(), List.of(), null),
                            actorId)
                    .id();
            seeded = true;
        }

        RecipePhase phase;
        Optional<RecipePhase> run = repository.listPhases(versionId).stream()
                .filter(p -> PHASE_CODE.equalsIgnoreCase(p.phaseCode()))
                .findFirst();
        if (run.isPresent()) {
            phase = run.get();
        } else {
            phase = insertRunPhase(versionId, tags);
            seeded = true;
        }

        SeedRulesOutcome rules = ensureRules(versionId, phase.id(), tags, actorId);
        if (rules.insertedAny()) {
            seeded = true;
        }

        return new SeedOutcome(
                recipeInserted,
                new RecipeDemoSeedResponse(recipe.id(), versionId, phase.id(), rules.ruleIds(), seeded));
    }

    private void assertSeedEnabled() {
        if (!properties.isDemoSeedEnabled()) {
            throw new RecipeException(
                    RecipeErrorCode.RECIPE_DEMO_SEED_DISABLED,
                    "Recipe demo seed is disabled",
                    HttpStatus.FORBIDDEN);
        }
    }

    private boolean ensurePresetRecipe(String siteId, String lineId, String actorId) {
        Instant now = clock.instant();
        Recipe draft = new Recipe(
                idGenerator.newId(),
                siteId,
                lineId,
                PRESET_CODE,
                "Commissioning preset",
                "Dev/demo commissioning recipe (generic)",
                actorId,
                now);
        return repository.insertRecipeOnConflictDoNothing(draft);
    }

    private RecipePhase insertRunPhase(UUID versionId, TagPair tags) {
        double setpoint = setpointValue(tags.pv());
        var response = recipeService.addPhase(
                versionId,
                new RecipePhaseRequest(
                        1,
                        PHASE_CODE,
                        "Run",
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(new TargetSetpointDto(tags.pv().tagCode(), setpoint, null, tags.pv().unit())),
                        List.of(tags.mv().tagCode())));
        return repository
                .findPhase(response.id())
                .orElseThrow(() -> new IllegalStateException("phase missing after insert"));
    }

    private SeedRulesOutcome ensureRules(UUID versionId, UUID phaseId, TagPair tags, String actorId) {
        Map<String, UUID> existing = ruleService.listRules(versionId).stream()
                .collect(Collectors.toMap(RecipeRuleDtos.RecipeRuleResponse::ruleKey, r -> r.id(), (a, b) -> a));
        List<UUID> ids = new ArrayList<>();
        boolean inserted = false;
        for (String key : RULE_KEYS) {
            if (existing.containsKey(key)) {
                ids.add(existing.get(key));
                continue;
            }
            RecipeRuleRequest request = buildRule(key, phaseId, tags, actorId);
            ids.add(ruleService.createRule(versionId, request).id());
            inserted = true;
        }
        return new SeedRulesOutcome(ids, inserted);
    }

    private RecipeRuleRequest buildRule(String ruleKey, UUID phaseId, TagPair tags, String actorId) {
        LineTagInfo pvMeta = scopeLookup
                .findLineTagByCode(tags.pv().siteId(), tags.pv().lineId(), tags.pv().tagCode())
                .orElseThrow();
        double band = Math.max(pvMeta.deadband(), 1e-6);
        RuleCondition condition =
                switch (ruleKey) {
                    case "commission-shadow" -> allOf(predicate(
                            SignalMetric.VALUE,
                            tags.pv().tagCode(),
                            ComparisonOperator.GT,
                            finiteMin(tags.pv()),
                            null,
                            null));
                    case "commission-alert" -> allOf(predicate(
                            SignalMetric.D1,
                            tags.pv().tagCode(),
                            ComparisonOperator.OUTSIDE,
                            null,
                            -band,
                            band));
                    case "commission-propose" -> allOf(predicate(
                            SignalMetric.DELTA_FROM_SETPOINT,
                            tags.pv().tagCode(),
                            ComparisonOperator.GT,
                            band,
                            null,
                            null));
                    default -> throw new IllegalArgumentException(ruleKey);
                };
        RuleExecutionMode mode =
                switch (ruleKey) {
                    case "commission-shadow" -> RuleExecutionMode.SHADOW;
                    case "commission-alert" -> RuleExecutionMode.ALERT;
                    case "commission-propose" -> RuleExecutionMode.PROPOSE_COMMAND;
                    default -> throw new IllegalArgumentException(ruleKey);
                };
        RuleAction action =
                switch (mode) {
                    case SHADOW -> emptyAction();
                    case ALERT -> new RuleAction(
                            null, null, null, null, null, "WARNING", "Process value rate outside the tag deadband band");
                    case PROPOSE_COMMAND -> new RuleAction(
                            tags.mv().tagCode(),
                            TargetCalculationMode.DELTA_FROM_LIVE,
                            proposeDelta(tags.mv()),
                            300,
                            "Conservative trim within registry bounds",
                            null,
                            null);
                    default -> emptyAction();
                };
        return new RecipeRuleRequest(
                phaseId,
                ruleKey,
                ruleKey,
                100,
                mode,
                condition,
                action,
                0,
                0,
                null,
                null,
                null,
                actorId,
                true);
    }

    private static RuleAction emptyAction() {
        return new RuleAction(null, null, null, null, null, null, null);
    }

    private static GroupCondition allOf(RuleCondition child) {
        return new GroupCondition("ALL", List.of(child));
    }

    private static PredicateCondition predicate(
            SignalMetric metric,
            String tagCode,
            ComparisonOperator operator,
            Double threshold,
            Double low,
            Double high) {
        return new PredicateCondition("PREDICATE", metric, tagCode, operator, threshold, low, high, null);
    }

    private double finiteMin(ActiveTagInfo tag) {
        return tag.minValue() != null && Double.isFinite(tag.minValue()) ? tag.minValue() : 0;
    }

    private double setpointValue(ActiveTagInfo pv) {
        Double min = pv.minValue();
        Double max = pv.maxValue();
        if (min != null && max != null && Double.isFinite(min) && Double.isFinite(max) && min < max) {
            return (min + max) / 2.0;
        }
        if (min != null && Double.isFinite(min)) {
            return min;
        }
        return 0;
    }

    private double proposeDelta(ActiveTagInfo mv) {
        Double min = mv.minValue();
        Double max = mv.maxValue();
        double span = 0;
        if (min != null && max != null && Double.isFinite(min) && Double.isFinite(max) && max > min) {
            span = max - min;
        }
        if (span > 0) {
            if ("INT".equalsIgnoreCase(mv.dataType())) {
                return Math.max(1, Math.round(span / 100.0));
            }
            return span / 100.0;
        }
        return 1;
    }

    private TagPair pickTags(String siteId, String lineId) {
        List<ActiveTagInfo> active = activeTagLookup.listActiveTags(siteId, lineId);
        Map<UUID, SignalRole> roles = semanticsRepository.listByLine(siteId, lineId).stream()
                .collect(Collectors.toMap(TagProcessSemantics::tagId, TagProcessSemantics::signalRole, (a, b) -> a));
        List<ActiveTagInfo> numeric =
                active.stream().filter(this::isNumeric).toList();
        ActiveTagInfo pv = numeric.stream()
                .filter(t -> roles.get(t.id()) == SignalRole.PV)
                .findFirst()
                .orElseGet(() -> numeric.stream().filter(t -> !t.writable()).findFirst().orElse(null));
        if (pv == null && !numeric.isEmpty()) {
            pv = numeric.getFirst();
        }
        ActiveTagInfo mv = null;
        if (pv != null) {
            UUID pvId = pv.id();
            mv = numeric.stream()
                    .filter(t -> t.writable() && !t.id().equals(pvId))
                    .filter(t -> roles.get(t.id()) == SignalRole.MV)
                    .findFirst()
                    .orElseGet(() -> numeric.stream()
                            .filter(t -> t.writable() && !t.id().equals(pvId))
                            .findFirst()
                            .orElse(null));
        }
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        if (pv == null) {
            fields.add(new RecipeErrorResponse.FieldErrorDetail("pv", "no active numeric PV-class tag"));
        }
        if (mv == null) {
            fields.add(new RecipeErrorResponse.FieldErrorDetail("mv", "no active writable numeric MV tag"));
        }
        if (!fields.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.RECIPE_DEMO_SEED_INSUFFICIENT_TAGS,
                    "Insufficient active tags for commissioning preset",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    fields);
        }
        return new TagPair(pv, mv);
    }

    private boolean isNumeric(ActiveTagInfo tag) {
        String dt = tag.dataType();
        return "FLOAT".equalsIgnoreCase(dt) || "INT".equalsIgnoreCase(dt);
    }

    public record SeedOutcome(boolean recipeCreatedThisCall, RecipeDemoSeedResponse response) {}

    private record SeedRulesOutcome(List<UUID> ruleIds, boolean insertedAny) {}

    private record TagPair(ActiveTagInfo pv, ActiveTagInfo mv) {}
}
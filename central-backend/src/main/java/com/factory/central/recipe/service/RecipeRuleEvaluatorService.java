package com.factory.central.recipe.service;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.command.CommandProvenance;
import com.factory.central.command.CommandService;
import com.factory.central.command.RecipeCommandExecutionResult;
import com.factory.central.command.RecipeCommandRequest;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeRuleExecutionLog;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.domain.RuleExecutionOutcome;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.rule.DwellEpochRegistry;
import com.factory.central.recipe.rule.RuleEvalTask;
import com.factory.central.recipe.rule.ast.RuleAstEvaluator;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.rule.ast.TargetCalculationMode;
import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.stream.BatchStreamEvent;
import com.factory.central.stream.BatchStreamSink;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.LongNode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

@Service
public class RecipeRuleEvaluatorService {

    private record DwellKey(UUID batchRunId, UUID ruleId) {}

    private record DwellState(long lineEpoch, Map<String, Long> tagEpochs, Instant startedAt) {}

    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final BatchRunJdbcRepository batchRepository;
    private final RecipeRuleExecutionLogJdbcRepository executionLogRepository;
    private final RecipeProposalService proposalService;
    private final AutomationPolicyService automationPolicyService;
    private final AutoCommandCircuitBreaker circuitBreaker;
    private final CommandService commandService;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final RuleAstValidator astValidator;
    private final RecipeProperties properties;
    private final RecipeIdGenerator idGenerator;
    private final BatchStreamSink batchStreamSink;
    private final Clock clock;
    private final RecipeMetrics recipeMetrics;

    private final ConcurrentHashMap<DwellKey, DwellState> dwellState = new ConcurrentHashMap<>();
    private final DwellEpochRegistry dwellEpochRegistry;

    public RecipeRuleEvaluatorService(
            RecipeRuleJdbcRepository ruleRepository,
            RecipeJdbcRepository recipeRepository,
            BatchRunJdbcRepository batchRepository,
            RecipeRuleExecutionLogJdbcRepository executionLogRepository,
            RecipeProposalService proposalService,
            AutomationPolicyService automationPolicyService,
            AutoCommandCircuitBreaker circuitBreaker,
            @Lazy CommandService commandService,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            DwellEpochRegistry dwellEpochRegistry,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            RuleAstValidator astValidator,
            RecipeProperties properties,
            RecipeIdGenerator idGenerator,
            @Lazy BatchStreamSink batchStreamSink,
            Clock clock,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    RecipeMetrics recipeMetrics) {
        this.ruleRepository = ruleRepository;
        this.recipeRepository = recipeRepository;
        this.batchRepository = batchRepository;
        this.executionLogRepository = executionLogRepository;
        this.proposalService = proposalService;
        this.automationPolicyService = automationPolicyService;
        this.circuitBreaker = circuitBreaker;
        this.commandService = commandService;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.dwellEpochRegistry = dwellEpochRegistry;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.astValidator = astValidator;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.batchStreamSink = batchStreamSink;
        this.clock = clock;
        this.recipeMetrics = recipeMetrics;
    }

    public void evaluateTask(RuleEvalTask task) {
        List<RecipeRule> rules = ruleRepository.listEnabledForVersion(task.recipeVersionId());
        if (rules.isEmpty()) {
            return;
        }
        RecipeVersion version = recipeRepository.findVersion(task.recipeVersionId()).orElse(null);
        if (version == null || version.status() != RecipeVersionStatus.APPROVED) {
            return;
        }
        Recipe recipe = recipeRepository.findRecipe(version.recipeId()).orElse(null);
        if (recipe == null) {
            return;
        }
        List<RecipePhase> phases = recipeRepository.listPhases(task.recipeVersionId());
        Instant phaseEnteredAt = batchRepository
                .latestPhaseEnteredAt(task.batchRunId(), task.currentPhaseId())
                .orElse(task.sourceTimestamp());
        Map<String, Double> setpoints = setpointsForPhase(phases, task.currentPhaseId());

        for (RecipeRule rule : rules) {
            if (!ruleApplies(rule, task)) {
                continue;
            }
            if (!conditionMatches(rule, task, phaseEnteredAt, setpoints)) {
                resetDwell(task, rule);
                continue;
            }
            if (!dwellSatisfied(task, rule)) {
                continue;
            }
            if (!cooldownSatisfied(task, rule)) {
                continue;
            }
            executeMatchedRule(task, rule, recipe, version, phases, setpoints, phaseEnteredAt);
        }
    }

    private boolean ruleApplies(RecipeRule rule, RuleEvalTask task) {
        if (rule.phaseId() != null && !rule.phaseId().equals(task.currentPhaseId())) {
            return false;
        }
        List<String> refs = astValidator.referencedTagCodes(rule.condition());
        if (refs.stream().anyMatch(t -> t.equalsIgnoreCase(task.triggeringTagCode()))) {
            return true;
        }
        return referencesPhaseElapsed(rule.condition());
    }

    private boolean referencesPhaseElapsed(RuleCondition condition) {
        if (condition instanceof com.factory.central.recipe.rule.ast.PredicateCondition pred) {
            return pred.metric() == com.factory.central.recipe.rule.ast.SignalMetric.PHASE_ELAPSED_SEC;
        }
        if (condition instanceof com.factory.central.recipe.rule.ast.GroupCondition group && group.conditions() != null) {
            for (RuleCondition child : group.conditions()) {
                if (referencesPhaseElapsed(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean conditionMatches(
            RecipeRule rule, RuleEvalTask task, Instant phaseEnteredAt, Map<String, Double> setpoints) {
        TagSignalSnapshot triggerSnap = task.tagSnapshots().get(task.triggeringTagCode());
        return RuleAstEvaluator.evaluate(
                rule.condition(),
                task.triggeringTagCode(),
                task.triggeringNumericValue(),
                triggerSnap,
                task.tagSnapshots(),
                phaseEnteredAt,
                task.sourceTimestamp(),
                setpoints,
                properties.getRule().getDefaultMinR2());
    }

    private void resetDwell(RuleEvalTask task, RecipeRule rule) {
        dwellState.remove(new DwellKey(task.batchRunId(), rule.id()));
    }

    private boolean dwellSatisfied(RuleEvalTask task, RecipeRule rule) {
        if (rule.dwellSeconds() <= 0) {
            return true;
        }
        if (!epochsMatch(task, rule)) {
            dwellState.put(
                    new DwellKey(task.batchRunId(), rule.id()),
                    new DwellState(
                            task.lineDwellResetEpoch(),
                            task.tagDwellResetEpochs(),
                            task.sourceTimestamp()));
            return false;
        }
        DwellKey key = new DwellKey(task.batchRunId(), rule.id());
        DwellState existing = dwellState.get(key);
        if (existing == null || !sameEpochs(existing, task)) {
            dwellState.put(
                    key,
                    new DwellState(
                            task.lineDwellResetEpoch(),
                            task.tagDwellResetEpochs(),
                            task.sourceTimestamp()));
            return false;
        }
        long elapsedMs = Duration.between(existing.startedAt(), task.sourceTimestamp()).toMillis();
        return elapsedMs >= rule.dwellSeconds() * 1000L;
    }

    private boolean cooldownSatisfied(RuleEvalTask task, RecipeRule rule) {
        if (rule.cooldownSeconds() <= 0) {
            return true;
        }
        Instant last = executionLogRepository.lastFiredAt(task.batchRunId(), rule.id());
        if (last == null) {
            return true;
        }
        return Duration.between(last, task.sourceTimestamp()).getSeconds() >= rule.cooldownSeconds();
    }

    private void executeMatchedRule(
            RuleEvalTask task,
            RecipeRule rule,
            Recipe recipe,
            RecipeVersion version,
            List<RecipePhase> phases,
            Map<String, Double> setpoints,
            Instant phaseEnteredAt) {
        var fresh = batchRepository.findFreshState(task.batchRunId());
        if (fresh.isEmpty() || !"RUNNING".equals(fresh.get().status())
                || !Objects.equals(fresh.get().currentPhaseId(), task.currentPhaseId())) {
            return;
        }
        Map<String, Object> inputVector = buildInputVector(task);
        switch (rule.executionMode()) {
            case SHADOW -> log(task, rule, RuleExecutionOutcome.SHADOW_MATCHED, inputVector, null, null, null);
            case ALERT -> {
                log(task, rule, RuleExecutionOutcome.ALERT_EMITTED, inputVector, null, null, null);
                batchStreamSink.publishBatchEvent(BatchStreamEvent.ruleAlert(
                        task.siteId(),
                        task.lineId(),
                        task.batchRunId(),
                        task.sourceTimestamp(),
                        new BatchStreamEvent.RuleAlertPayload(
                                rule.id(),
                                rule.ruleKey(),
                                task.currentPhaseId(),
                                rule.action().alertSeverity() == null
                                        ? "WARNING"
                                        : rule.action().alertSeverity(),
                                rule.action().alertMessage(),
                                inputVector)));
            }
            case PROPOSE_COMMAND -> handlePropose(task, rule, inputVector);
            case AUTO_COMMAND -> handleAuto(task, rule, recipe, version, fresh.get(), inputVector, setpoints);
        }
    }

    private void handlePropose(RuleEvalTask task, RecipeRule rule, Map<String, Object> inputVector) {
        TargetResult target = computeTarget(task, rule, Map.of());
        if (target == null) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID, inputVector, "target", null, null);
            return;
        }
        var created = proposalService.createOrDedupe(
                task.batchRunId(),
                rule,
                task.currentPhaseId(),
                task.siteId(),
                task.lineId(),
                rule.action().targetTagCode(),
                target.stored(),
                formatReason(rule, target.stored(), task),
                inputVector);
        created.proposalId()
                .ifPresent(id -> log(task, rule, created.outcome(), inputVector, null, null, id));
    }

    private void handleAuto(
            RuleEvalTask task,
            RecipeRule rule,
            Recipe recipe,
            RecipeVersion version,
            BatchRunJdbcRepository.BatchRunFreshState fresh,
            Map<String, Object> inputVector,
            Map<String, Double> setpoints) {
        if (circuitBreaker.isOpen(task.batchRunId()) || fresh.autoCircuitOpen()) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_CIRCUIT_OPEN, inputVector, null, null, null);
            return;
        }
        boolean global = properties.isAutoCommandEnabled();
        boolean line = automationPolicyService.isLineAutoEnabled(task.siteId(), task.lineId());
        boolean batch = fresh.autoCommandEnabled();
        if (!global || !line || !batch) {
            TargetResult target = computeTarget(task, rule, setpoints);
            if (target == null) {
                log(task, rule, RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID, inputVector, null, null, null);
                return;
            }
            var created = proposalService.createOrDedupe(
                    task.batchRunId(),
                    rule,
                    task.currentPhaseId(),
                    task.siteId(),
                    task.lineId(),
                    rule.action().targetTagCode(),
                    target.stored(),
                    formatReason(rule, target.stored(), task),
                    inputVector);
            created.proposalId()
                    .ifPresent(id -> log(task, rule, RuleExecutionOutcome.DOWNGRADED_TO_PROPOSAL, inputVector, null, null, id));
            return;
        }
        if (!edgeOnline(task.siteId())) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID, inputVector, "edge", null, null);
            return;
        }
        String tagCode = rule.action().targetTagCode();
        if (commandService.hasInFlightCommand(task.siteId(), task.lineId(), tagCode)) {
            log(task, rule, RuleExecutionOutcome.SKIPPED_IN_FLIGHT, inputVector, null, null, null);
            return;
        }
        TargetResult target = computeTarget(task, rule, setpoints);
        if (target == null) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID, inputVector, null, null, null);
            return;
        }
        Double live = liveValue(task.siteId(), task.lineId(), tagCode);
        if (live != null
                && rule.maxDeltaPerCommand() != null
                && Math.abs(target.numeric() - live) > rule.maxDeltaPerCommand()) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_STEP_LIMIT, inputVector, null, null, null);
            return;
        }
        Instant hourAgo = task.sourceTimestamp().minus(Duration.ofHours(1));
        if (rule.maxAutoCommandsPerHour() != null) {
            long count = commandService.countRecipeAutoSince(task.batchRunId(), rule.id(), hourAgo);
            if (count >= rule.maxAutoCommandsPerHour()) {
                log(task, rule, RuleExecutionOutcome.BLOCKED_RATE_CAP, inputVector, null, null, null);
                return;
            }
        }
        if (rule.maxAutoCommandsPerBatch() != null) {
            long count = commandService.countRecipeAutoInBatch(task.batchRunId(), rule.id());
            if (count >= rule.maxAutoCommandsPerBatch()) {
                log(task, rule, RuleExecutionOutcome.BLOCKED_RATE_CAP, inputVector, null, null, null);
                return;
            }
        }
        var tag = scopeLookup.findLineTagByCode(task.siteId(), task.lineId(), tagCode).orElse(null);
        if (tag == null || !livenessService.isLive(task.siteId(), task.lineId(), tagCode)) {
            log(task, rule, RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID, inputVector, null, null, null);
            return;
        }
        String requestedBy = "system:recipe:"
                + recipe.code()
                + ":v"
                + version.versionNumber()
                + ":"
                + rule.ruleKey();
        JsonNode jsonTarget = target.json();
        Instant minCreated = fresh.autoCommandArmedAt();
        RecipeCommandRequest request = new RecipeCommandRequest(
                task.siteId(),
                task.lineId(),
                tag.id(),
                tag.tagCode(),
                jsonTarget,
                requestedBy,
                formatReason(rule, target.stored(), task),
                CommandProvenance.recipeAuto(task.batchRunId(), rule.id()),
                minCreated);
        RecipeCommandExecutionResult result = commandService.executeRecipeCommand(request);
        if (result.status().name().startsWith("VALIDATED")) {
            log(task, rule, RuleExecutionOutcome.AUTO_DISPATCHED, inputVector, null, result.commandId(), null);
            batchStreamSink.publishBatchEvent(BatchStreamEvent.autoCommandDispatched(
                    task.siteId(),
                    task.lineId(),
                    task.batchRunId(),
                    task.sourceTimestamp(),
                    new BatchStreamEvent.AutoCommandPayload(
                            rule.id(),
                            rule.ruleKey(),
                            result.commandId(),
                            tagCode,
                            target.stored(),
                            result.status().asString())));
        } else {
            if (com.factory.central.command.CommandErrorCode.CRITICAL_TAG_AUTO_FORBIDDEN.equals(
                    result.errorCode())) {
                log(task, rule, RuleExecutionOutcome.BLOCKED_CRITICAL_TAG, inputVector, result.message(), null, null);
            } else {
                log(
                        task,
                        rule,
                        RuleExecutionOutcome.AUTO_REJECTED_COMMAND,
                        inputVector,
                        result.message(),
                        result.commandId(),
                        null);
            }
        }
    }

    private void log(
            RuleEvalTask task,
            RecipeRule rule,
            RuleExecutionOutcome outcome,
            Map<String, Object> inputVector,
            String detail,
            UUID commandId,
            UUID proposalId) {
        executionLogRepository.insert(new RecipeRuleExecutionLog(
                idGenerator.newId(),
                task.batchRunId(),
                rule.id(),
                task.currentPhaseId(),
                task.sourceTimestamp(),
                inputVector,
                rule.executionMode(),
                outcome,
                detail,
                commandId,
                proposalId));
        if (recipeMetrics != null) {
            recipeMetrics.recordRuleTrigger(
                    task.siteId(), task.lineId(), rule.executionMode().name(), outcome.name());
        }
    }

    private Map<String, Object> buildInputVector(RuleEvalTask task) {
        Map<String, Object> vector = new LinkedHashMap<>();
        vector.put("triggerTag", task.triggeringTagCode());
        vector.put("triggerValue", task.triggeringNumericValue());
        vector.put("quality", task.triggeringQuality());
        return vector;
    }

    private record TargetResult(double numeric, String stored, JsonNode json) {}

    private TargetResult computeTarget(RuleEvalTask task, RecipeRule rule, Map<String, Double> setpoints) {
        var action = rule.action();
        if (action.targetTagCode() == null || action.value() == null) {
            return null;
        }
        var tag = scopeLookup.findLineTagByCode(task.siteId(), task.lineId(), action.targetTagCode()).orElse(null);
        if (tag == null) {
            return null;
        }
        double target = action.value();
        if (action.calculationMode() == TargetCalculationMode.DELTA_FROM_LIVE) {
            Double live = liveValue(task.siteId(), task.lineId(), action.targetTagCode());
            if (live == null) {
                return null;
            }
            target = live + action.value();
        } else if (action.calculationMode() == TargetCalculationMode.OFFSET_FROM_SETPOINT) {
            Double sp = setpoints.get(action.targetTagCode());
            if (sp == null) {
                return null;
            }
            target = sp + action.value();
        }
        if ("INT".equalsIgnoreCase(tag.dataType())) {
            long asLong = Math.round(target);
            if (Math.abs(target - asLong) > 1e-9) {
                return null;
            }
            return new TargetResult(asLong, Long.toString(asLong), new LongNode(asLong));
        }
        String stored = BigDecimal.valueOf(target).stripTrailingZeros().toPlainString();
        return new TargetResult(target, stored, new DecimalNode(BigDecimal.valueOf(target)));
    }

    private Double liveValue(String siteId, String lineId, String tagCode) {
        return latestTagCache.get(siteId, lineId, tagCode).map(this::numericValue).orElse(null);
    }

    private Double numericValue(LatestTagState state) {
        Object v = state.value();
        if (v instanceof Number number) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        if (v instanceof String text) {
            try {
                double d = Double.parseDouble(text.trim());
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private boolean edgeOnline(String siteId) {
        Instant now = clock.instant();
        var site = edgeHealthCache
                .get(siteId)
                .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                .orElse(EdgeHealthEvaluator.unknownView(siteId, now));
        return site.status() == EdgeHealthStatus.ONLINE;
    }

    private String formatReason(RecipeRule rule, String proposedValue, RuleEvalTask task) {
        String template = rule.action().reasonTemplate();
        if (template == null) {
            return "Recipe rule " + rule.ruleKey();
        }
        return template
                .replace("{ruleKey}", rule.ruleKey())
                .replace("{tagCode}", rule.action().targetTagCode() == null ? "" : rule.action().targetTagCode())
                .replace("{proposedValue}", proposedValue == null ? "" : proposedValue)
                .replace("{phaseCode}", task.currentPhaseId() == null ? "" : task.currentPhaseId().toString());
    }

    private static Map<String, Double> setpointsForPhase(List<RecipePhase> phases, UUID phaseId) {
        Map<String, Double> map = new HashMap<>();
        if (phaseId == null) {
            return map;
        }
        for (RecipePhase phase : phases) {
            if (!phase.id().equals(phaseId)) {
                continue;
            }
            for (TargetSetpoint sp : phase.targetSetpoints()) {
                if (sp.tagCode() != null) {
                    map.put(sp.tagCode(), sp.targetValue());
                }
            }
        }
        return map;
    }

    private boolean epochsMatch(RuleEvalTask task, RecipeRule rule) {
        if (task.lineDwellResetEpoch() != dwellEpochRegistry.currentLineEpoch(task.lineKey())) {
            return false;
        }
        for (String tag : astValidator.referencedTagCodes(rule.condition())) {
            long expected = task.tagDwellResetEpochs().getOrDefault(tag, 0L);
            long actual = dwellEpochRegistry.tagEpoch(task.lineKey(), tag);
            if (expected != actual) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameEpochs(DwellState existing, RuleEvalTask task) {
        if (existing.lineEpoch() != task.lineDwellResetEpoch()) {
            return false;
        }
        for (var e : existing.tagEpochs().entrySet()) {
            if (!Objects.equals(task.tagDwellResetEpochs().get(e.getKey()), e.getValue())) {
                return false;
            }
        }
        return true;
    }
}
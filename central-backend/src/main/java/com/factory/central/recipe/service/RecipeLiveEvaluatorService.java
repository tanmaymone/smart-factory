package com.factory.central.recipe.service;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.command.CommandProvenance;
import com.factory.central.command.CommandService;
import com.factory.central.command.RecipeCommandRequest;
import com.factory.central.command.RecipeCommandResult;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.domain.RecipeExecutionOutcome;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.persistence.RecipeExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.rule.RecipeDwellTracker;
import com.factory.central.recipe.rule.RecipeEvalTask;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleAstEvaluator;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.stream.RecipeStreamEvent;
import com.factory.central.stream.RecipeStreamSink;
import com.fasterxml.jackson.databind.node.DecimalNode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RecipeLiveEvaluatorService {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeExecutionLogJdbcRepository executionLogRepository;
    private final RecipeDwellTracker dwellTracker;
    private final CommandService commandService;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final RuleAstValidator astValidator;
    private final RecipeProperties properties;
    private final RecipeIdGenerator idGenerator;
    private final RecipeStreamSink recipeStreamSink;
    private final LineSignalEngine lineSignalEngine;
    private final Clock clock;
    private final RecipeMetrics recipeMetrics;
    private final TransactionTemplate tx1;
    private final TransactionTemplate tx2;
    private final RegistryScopeLookup scopeLookup;

    public RecipeLiveEvaluatorService(
            RecipeJdbcRepository recipeRepository,
            RecipeExecutionLogJdbcRepository executionLogRepository,
            RecipeDwellTracker dwellTracker,
            @Lazy CommandService commandService,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            RuleAstValidator astValidator,
            RecipeProperties properties,
            RecipeIdGenerator idGenerator,
            @Lazy RecipeStreamSink recipeStreamSink,
            @Lazy LineSignalEngine lineSignalEngine,
            Clock clock,
            RecipeMetrics recipeMetrics,
            PlatformTransactionManager transactionManager,
            RegistryScopeLookup scopeLookup) {
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.dwellTracker = dwellTracker;
        this.commandService = commandService;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.astValidator = astValidator;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.recipeStreamSink = recipeStreamSink;
        this.lineSignalEngine = lineSignalEngine;
        this.clock = clock;
        this.recipeMetrics = recipeMetrics;
        this.tx1 = new TransactionTemplate(transactionManager);
        this.tx2 = new TransactionTemplate(transactionManager);
        this.tx2.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.scopeLookup = scopeLookup;
    }

    public void evaluateTask(RecipeEvalTask task) {
        Recipe recipe = recipeRepository.findRecipe(task.recipeId()).orElse(null);
        if (recipe == null || !recipe.live() || !task.liveVersionId().equals(recipe.liveVersionId())) {
            return;
        }
        RecipeVersion version = recipeRepository.findVersion(task.liveVersionId()).orElse(null);
        if (version == null || version.condition() == null || version.action() == null) {
            return;
        }
        Instant now = task.sourceTimestamp() == null ? clock.instant() : task.sourceTimestamp();
        TagSignalSnapshot triggerSnap = task.tagSnapshots().get(task.triggeringTagCode());
        boolean matched = RuleAstEvaluator.evaluate(
                version.condition(),
                task.triggeringTagCode(),
                task.triggeringNumericValue(),
                triggerSnap,
                task.tagSnapshots(),
                properties.getRule().getDefaultMinR2());
        if (!matched) {
            dwellTracker.clearDwell(task.recipeId());
            return;
        }
        if (!dwellTracker.dwellSatisfied(
                task.recipeId(),
                task.liveEpoch(),
                version.dwellSeconds(),
                now,
                task.lineDwellResetEpoch(),
                task.tagDwellResetEpochs())) {
            insertLog(task, RecipeExecutionOutcome.MATCHED_DWELL_WAIT, null, null, task.tagSnapshots());
            return;
        }
        if (!dwellTracker.cooldownSatisfied(task.recipeId(), version.cooldownSeconds(), now)) {
            insertLog(task, RecipeExecutionOutcome.SKIPPED_COOLDOWN, null, null, task.tagSnapshots());
            return;
        }
        if (!edgeOnline(task.siteId()) || !signalsFresh(task, version)) {
            RecipeExecutionOutcome outcome =
                    edgeOnline(task.siteId()) ? RecipeExecutionOutcome.BLOCKED_SIGNAL_INVALID
                            : RecipeExecutionOutcome.BLOCKED_EDGE_OFFLINE;
            insertLog(task, outcome, null, null, task.tagSnapshots());
            return;
        }
        RuleAction action = version.action();
        if (commandService.hasInFlightCommand(task.siteId(), task.lineId(), action.targetTagCode())) {
            insertLog(task, RecipeExecutionOutcome.SKIPPED_IN_FLIGHT, null, null, task.tagSnapshots());
            return;
        }
        if (action.maxDeltaPerCommand() != null) {
            LatestTagState live = latestTagCache
                    .get(task.siteId(), task.lineId(), action.targetTagCode())
                    .orElse(null);
            Double liveValue = numeric(live);
            if (live == null
                    || liveValue == null
                    || !"GOOD".equalsIgnoreCase(live.quality() == null ? "" : live.quality())
                    || stale(live, task.siteId())) {
                insertLog(task, RecipeExecutionOutcome.BLOCKED_SIGNAL_INVALID, "target live value missing", null, task.tagSnapshots());
                return;
            }
            if (Math.abs(action.targetValue() - liveValue) > action.maxDeltaPerCommand()) {
                insertLog(task, RecipeExecutionOutcome.BLOCKED_STEP_LIMIT, null, null, task.tagSnapshots());
                return;
            }
        }
        DispatchOutcome dispatched = tx1.execute(status -> dispatchTx1(task, recipe, version, action));
        if (dispatched == null) {
            return;
        }
        if (dispatched.result() instanceof RecipeCommandResult.Dispatched) {
            dwellTracker.recordFired(task.recipeId(), now);
        }
        afterTx1(task, dispatched);
    }

    private DispatchOutcome dispatchTx1(RecipeEvalTask task, Recipe captured, RecipeVersion version, RuleAction action) {
        Recipe locked = recipeRepository.lockRecipeForShare(task.recipeId()).orElse(null);
        if (locked == null
                || !locked.live()
                || !task.liveVersionId().equals(locked.liveVersionId())
                || locked.liveEpoch() != task.liveEpoch()) {
            return null;
        }
        var tag = scopeLookup
                .findLineTagByCode(task.siteId(), task.lineId(), action.targetTagCode())
                .orElse(null);
        RecipeCommandRequest request = new RecipeCommandRequest(
                task.siteId(),
                task.lineId(),
                tag == null ? null : tag.id(),
                tag == null ? action.targetTagCode() : null,
                DecimalNode.valueOf(BigDecimal.valueOf(action.targetValue())),
                "system:recipe:" + captured.code() + ":v" + version.versionNumber(),
                "Live recipe " + captured.code(),
                CommandProvenance.recipeAuto(captured.id(), version.id()),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        RecipeCommandResult result = commandService.executeRecipeCommand(request);
        RecipeExecutionOutcome outcome;
        UUID commandId = null;
        String detail = null;
        if (result instanceof RecipeCommandResult.Dispatched dispatched) {
            outcome = RecipeExecutionOutcome.AUTO_DISPATCHED;
            commandId = dispatched.commandId();
        } else if (result instanceof RecipeCommandResult.SkippedInFlight) {
            outcome = RecipeExecutionOutcome.SKIPPED_IN_FLIGHT;
        } else if (result instanceof RecipeCommandResult.BlockedCriticalTag) {
            outcome = RecipeExecutionOutcome.BLOCKED_CRITICAL_TAG;
        } else if (result instanceof RecipeCommandResult.RejectedValidation rejected) {
            outcome = RecipeExecutionOutcome.AUTO_REJECTED_COMMAND;
            commandId = rejected.commandId();
            detail = rejected.reason();
        } else if (result instanceof RecipeCommandResult.RejectedInterlock rejected) {
            outcome = RecipeExecutionOutcome.AUTO_REJECTED_COMMAND;
            commandId = rejected.commandId();
            detail = rejected.reason();
        } else {
            outcome = RecipeExecutionOutcome.AUTO_REJECTED_COMMAND;
        }
        insertLog(task, outcome, detail, commandId, task.tagSnapshots());
        return new DispatchOutcome(result, outcome, commandId);
    }

    private void afterTx1(RecipeEvalTask task, DispatchOutcome dispatched) {
        Runnable work = () -> {
            recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.execution(
                    task.siteId(),
                    task.lineId(),
                    task.recipeId(),
                    task.liveVersionId(),
                    dispatched.outcome().name(),
                    dispatched.commandId()));
            if (dispatched.result().isAutoRejected()
                    || dispatched.result() instanceof RecipeCommandResult.BlockedCriticalTag) {
                tx2.executeWithoutResult(status -> accountTx2(task, dispatched));
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    work.run();
                }
            });
        } else {
            work.run();
        }
    }

    @Transactional
    public void accountTx2(RecipeEvalTask task, DispatchOutcome dispatched) {
        Recipe recipe = recipeRepository.lockRecipeForUpdate(task.recipeId()).orElse(null);
        if (recipe == null
                || !recipe.live()
                || !task.liveVersionId().equals(recipe.liveVersionId())
                || recipe.liveEpoch() != task.liveEpoch()) {
            return;
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (dispatched.result() instanceof RecipeCommandResult.BlockedCriticalTag) {
            recipeRepository.clearLive(recipe.id(), "CRITICAL_TAG_AUTO_FORBIDDEN", "system:recipe", now);
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                        recipe.siteId(),
                        recipe.lineId(),
                        recipe.id(),
                        recipe.liveVersionId(),
                        false,
                        "CRITICAL_TAG_AUTO_FORBIDDEN"));
            });
            return;
        }
        recipeRepository.incrementFailures(recipe.id());
        Recipe updated = recipeRepository.findRecipe(recipe.id()).orElse(recipe);
        if (updated.consecutiveAutoFailures() >= properties.getRule().getCircuitBreakerThreshold()) {
            recipeRepository.clearLive(recipe.id(), "CIRCUIT_TRIPPED", "system:recipe", now);
            executionLogRepository.insert(new RecipeExecutionLog(
                    idGenerator.newId(),
                    recipe.id(),
                    task.liveVersionId(),
                    task.liveEpoch(),
                    recipe.siteId(),
                    recipe.lineId(),
                    now,
                    Map.of(),
                    RecipeExecutionOutcome.CIRCUIT_TRIPPED,
                    dispatched.commandId() == null ? null : dispatched.commandId().toString(),
                    null));
            recipeMetrics.recordAutoCircuitTrip(recipe.siteId(), recipe.lineId());
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(
                        RecipeStreamEvent.circuitTripped(recipe.siteId(), recipe.lineId(), recipe.id(), recipe.liveVersionId()));
            });
        }
    }

    private void insertLog(
            RecipeEvalTask task,
            RecipeExecutionOutcome outcome,
            String detail,
            UUID commandId,
            Map<String, TagSignalSnapshot> snapshots) {
        executionLogRepository.insert(new RecipeExecutionLog(
                idGenerator.newId(),
                task.recipeId(),
                task.liveVersionId(),
                task.liveEpoch(),
                task.siteId(),
                task.lineId(),
                clock.instant().truncatedTo(ChronoUnit.MICROS),
                inputVector(snapshots),
                outcome,
                detail,
                commandId));
        recipeMetrics.recordRuleTrigger(task.siteId(), task.lineId(), "LIVE", outcome.name());
    }

    private boolean edgeOnline(String siteId) {
        Instant now = clock.instant();
        EdgeHealthView site = edgeHealthCache
                .get(siteId)
                .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                .orElse(null);
        return site != null && site.status() == EdgeHealthStatus.ONLINE;
    }

    private boolean signalsFresh(RecipeEvalTask task, RecipeVersion version) {
        for (String tag : astValidator.referencedTagCodes(version.condition())) {
            TagSignalSnapshot snap = task.tagSnapshots().get(tag);
            if (snap == null) {
                return false;
            }
            if (usesDerivative(version.condition(), tag) && !snap.valid()) {
                return false;
            }
            if (snap.filteredValue() == null && (task.triggeringTagCode() == null
                    || !tag.equalsIgnoreCase(task.triggeringTagCode())
                    || task.triggeringNumericValue() == null)) {
                return false;
            }
        }
        return true;
    }

    private static boolean usesDerivative(com.factory.central.recipe.rule.ast.RuleCondition condition, String tag) {
        if (condition instanceof com.factory.central.recipe.rule.ast.GroupCondition group && group.conditions() != null) {
            for (var child : group.conditions()) {
                if (usesDerivative(child, tag)) {
                    return true;
                }
            }
            return false;
        }
        if (condition instanceof com.factory.central.recipe.rule.ast.PredicateCondition pred) {
            return pred.tagCode() != null
                    && pred.tagCode().equalsIgnoreCase(tag)
                    && (pred.metric() == com.factory.central.recipe.rule.ast.SignalMetric.D1
                            || pred.metric() == com.factory.central.recipe.rule.ast.SignalMetric.D2);
        }
        return false;
    }

    private boolean stale(LatestTagState live, String siteId) {
        Instant now = clock.instant();
        EdgeHealthView site = edgeHealthCache
                .get(siteId)
                .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                .orElse(null);
        if (site == null) {
            return true;
        }
        TagFreshness fresh = EdgeHealthEvaluator.evaluateTag(live, site, now, stalenessProperties);
        return fresh.stale();
    }

    private static Double numeric(LatestTagState live) {
        if (live == null || live.value() == null) {
            return null;
        }
        if (live.value() instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        try {
            double d = Double.parseDouble(String.valueOf(live.value()));
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Map<String, Object> inputVector(Map<String, TagSignalSnapshot> snapshots) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (snapshots == null) {
            return out;
        }
        for (TagSignalSnapshot snap : snapshots.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("value", snap.filteredValue());
            row.put("d1", snap.d1Value());
            row.put("d2", snap.d2Value());
            row.put("r2", snap.r2());
            row.put("quality", snap.valid() ? "GOOD" : snap.status().name());
            out.put(snap.tagCode(), row);
        }
        return out;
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

    record DispatchOutcome(RecipeCommandResult result, RecipeExecutionOutcome outcome, UUID commandId) {}
}

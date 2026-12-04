package com.factory.central.recipe.service.backtest;

import com.factory.central.ingestion.read.TelemetryWindowReadPort.RawTelemetrySampleRow;
import com.factory.central.quality.QualityGate;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.rule.RecipeRuleEvaluationSupport;
import com.factory.central.recipe.rule.RecipeRuleEvaluationSupport.TargetResult;
import com.factory.central.recipe.rule.RuleDwellCooldownTracker;
import com.factory.central.recipe.rule.ast.RuleAstEvaluator;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.TargetCalculationMode;
import com.factory.central.recipe.service.backtest.BatchPhaseAlignmentResolver.ReplayPhaseSegment;
import com.factory.central.recipe.service.backtest.RecipeBacktestLoadService.LoadedBacktestContext;
import com.factory.central.recipe.signal.DerivativeMode;
import com.factory.central.recipe.signal.RecipeTrackedTagResolver;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import com.factory.central.recipe.signal.TagSignalWindow;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestInputVectorDto;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestReplayWindowDto;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestRuleSummaryDto;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestSimulatedActionDto;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestTriggerEventDto;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class RecipeBacktestReplayer {

    private RecipeBacktestReplayer() {}

    public record ReplayResult(
            BacktestReplayWindowDto window,
            List<BacktestTriggerEventDto> triggers,
            List<BacktestRuleSummaryDto> ruleSummaries,
            boolean triggerEventsTruncated) {}

    public static ReplayResult replay(LoadedBacktestContext ctx, RecipeProperties properties, RuleAstValidator astValidator) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Backtest replay must not run inside an active database transaction");
        }
        List<RawTelemetrySampleRow> samples = ctx.telemetry().rows();
        Map<String, TagSignalWindow> windows = new LinkedHashMap<>();
        DerivativeMode mode = DerivativeMode.fromConfig(properties.getSignal().getDefaultMode());
        List<RecipeTrackedTagResolver.TrackedTag> tracked = ctx.signalTrackedTagCodes().stream()
                .map(code -> new RecipeTrackedTagResolver.TrackedTag(
                        code, ctx.tagInfoByCode().getOrDefault(code, null) == null
                                ? null
                                : ctx.tagInfoByCode().get(code).unit(),
                        0))
                .toList();
        for (RecipeTrackedTagResolver.TrackedTag tag : tracked) {
            windows.put(tag.tagCode(), new TagSignalWindow(tag.tagCode(), tag.unit(), mode, properties.getSignal()));
        }
        Map<String, Double> lastGoodTagValues = new HashMap<>();
        RuleDwellCooldownTracker dwellTracker = new RuleDwellCooldownTracker();
        List<RecipeRule> rules =
                ctx.rules().stream().sorted(Comparator.comparingInt(RecipeRule::priority)).toList();
        Map<UUID, String> phaseCodeById = ctx.targetPhases().stream()
                .collect(Collectors.toMap(RecipePhase::id, RecipePhase::phaseCode, (a, b) -> a));
        List<ReplayPhaseSegment> segments = ctx.phaseAlignment().segments();
        int segmentIndex = 0;
        UUID activePhaseId = segments.isEmpty() ? null : segments.getFirst().targetPhaseId();
        Instant phaseEnteredAt = segments.isEmpty() ? ctx.batch().startedAt() : segments.getFirst().from();
        long samplesEvaluated = 0;
        long samplesResetOrSkipped = 0;
        List<BacktestTriggerEventDto> triggers = new ArrayList<>();
        Map<UUID, long[]> summary = new HashMap<>();
        Map<UUID, List<Instant>> autoFires = new HashMap<>();
        int maxTriggers = properties.getBacktest().getMaxTriggerEvents();
        boolean triggerTruncated = false;
        long maxGapMs = properties.getSignal().getMaxGapMs();
        double defaultMinR2 = properties.getRule().getDefaultMinR2();

        for (RawTelemetrySampleRow sample : samples) {
            Instant time = sample.time();
            while (segmentIndex + 1 < segments.size() && !time.isBefore(segments.get(segmentIndex + 1).from())) {
                segmentIndex++;
                ReplayPhaseSegment seg = segments.get(segmentIndex);
                if (seg.targetPhaseId() != null && !seg.targetPhaseId().equals(activePhaseId)) {
                    dwellTracker.resetLineDwell();
                    activePhaseId = seg.targetPhaseId();
                    phaseEnteredAt = seg.from();
                }
            }
            String tagCode = sample.tagCode();
            Double numeric = sample.numericValue();
            String quality = sample.quality();
            boolean good = QualityGate.requireGood(quality) && numeric != null && Double.isFinite(numeric);
            if (good) {
                lastGoodTagValues.put(tagCode, numeric);
            } else {
                lastGoodTagValues.remove(tagCode);
            }
            TagSignalWindow window = windows.get(tagCode);
            if (window != null) {
                TagSignalWindow.IngestOutcome outcome = window.ingestHistorical(time, numeric, quality);
                if (outcome.resetReason() != null) {
                    dwellTracker.incrementTagEpoch(tagCode);
                    samplesResetOrSkipped++;
                }
            }
            for (var entry : windows.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(tagCode)) {
                    continue;
                }
                if (entry.getValue().applyReadTimeGapExpiry(time, maxGapMs)) {
                    dwellTracker.incrementTagEpoch(entry.getKey());
                }
            }
            if (window == null || !good) {
                continue;
            }
            samplesEvaluated++;
            Map<String, TagSignalSnapshot> snapshots = windows.values().stream()
                    .collect(Collectors.toMap(TagSignalWindow::tagCode, TagSignalWindow::snapshot, (a, b) -> b, LinkedHashMap::new));
            Map<String, Double> setpoints = RecipeRuleEvaluationSupport.setpointsForPhase(ctx.targetPhases(), activePhaseId);
            for (RecipeRule rule : rules) {
                if (!RecipeRuleEvaluationSupport.ruleApplies(rule, activePhaseId, tagCode, astValidator)) {
                    dwellTracker.resetDwellForRule(rule.id());
                    continue;
                }
                TagSignalSnapshot triggerSnap = snapshots.get(tagCode);
                if (!RuleAstEvaluator.evaluate(
                        rule.condition(),
                        tagCode,
                        numeric,
                        triggerSnap,
                        snapshots,
                        phaseEnteredAt,
                        time,
                        setpoints,
                        defaultMinR2)) {
                    dwellTracker.resetDwellForRule(rule.id());
                    continue;
                }
                if (!dwellTracker.dwellSatisfied(rule, time, astValidator)) {
                    continue;
                }
                if (!dwellTracker.cooldownSatisfied(rule, time)) {
                    continue;
                }
                List<String> gateNotes = new ArrayList<>();
                BacktestSimulatedActionDto simulatedAction = buildSimulatedAction(rule, lastGoodTagValues, setpoints, ctx.tagInfoByCode(), gateNotes);
                simulateRateAndStepLimits(rule, time, simulatedAction, lastGoodTagValues, autoFires, gateNotes);
                BacktestInputVectorDto inputVector = buildInputVector(tagCode, numeric, quality, triggerSnap);
                triggers.add(new BacktestTriggerEventDto(
                        time,
                        activePhaseId,
                        activePhaseId == null ? null : phaseCodeById.get(activePhaseId),
                        rule.id(),
                        rule.ruleKey(),
                        rule.executionMode(),
                        RuleExecutionMode.SHADOW,
                        inputVector,
                        simulatedAction,
                        List.copyOf(gateNotes)));
                dwellTracker.recordFired(rule, time);
                long[] counts = summary.computeIfAbsent(rule.id(), id -> new long[2]);
                counts[0]++;
                if (!gateNotes.isEmpty()) {
                    counts[1]++;
                }
                autoFires.computeIfAbsent(rule.id(), id -> new ArrayList<>()).add(time);
                if (triggers.size() >= maxTriggers) {
                    triggerTruncated = true;
                    break;
                }
            }
            if (triggerTruncated) {
                break;
            }
        }
        BacktestReplayWindowDto windowDto = new BacktestReplayWindowDto(
                ctx.batch().startedAt(),
                ctx.batch().endedAt(),
                ctx.telemetry().totalScanned(),
                samplesEvaluated,
                samplesResetOrSkipped,
                ctx.telemetry().truncated(),
                properties.getBacktest().getMaxSamples(),
                triggers.size(),
                triggerTruncated);
        List<BacktestRuleSummaryDto> ruleSummaries = rules.stream()
                .map(rule -> {
                    long[] counts = summary.getOrDefault(rule.id(), new long[2]);
                    return new BacktestRuleSummaryDto(
                            rule.id(),
                            rule.ruleKey(),
                            rule.name(),
                            rule.phaseId() == null ? null : phaseCodeById.get(rule.phaseId()),
                            rule.executionMode(),
                            counts[0],
                            counts[1]);
                })
                .toList();
        return new ReplayResult(windowDto, List.copyOf(triggers), ruleSummaries, triggerTruncated);
    }

    private static BacktestInputVectorDto buildInputVector(
            String tagCode, Double value, String quality, TagSignalSnapshot snap) {
        if (snap == null) {
            return new BacktestInputVectorDto(tagCode, value, quality, null, null, null, null, 0);
        }
        return new BacktestInputVectorDto(
                tagCode,
                value,
                quality,
                snap.filteredValue(),
                snap.d1Value(),
                snap.d2Value(),
                snap.r2(),
                snap.sampleCount());
    }

    private static BacktestSimulatedActionDto buildSimulatedAction(
            RecipeRule rule,
            Map<String, Double> lastGood,
            Map<String, Double> setpoints,
            Map<String, LineTagInfo> tagInfoByCode,
            List<String> gateNotes) {
        var action = rule.action();
        if (action == null) {
            return null;
        }
        if (rule.executionMode() == RuleExecutionMode.ALERT) {
            return new BacktestSimulatedActionDto(
                    null,
                    null,
                    null,
                    null,
                    action.alertSeverity(),
                    action.alertMessage());
        }
        if (action.targetTagCode() == null) {
            return null;
        }
        LineTagInfo tag = tagInfoByCode.get(action.targetTagCode());
        if (tag == null) {
            gateNotes.add("TARGET_TAG_MISSING_LIVE_VALUE");
            return null;
        }
        Double live = lastGood.get(action.targetTagCode());
        if (action.calculationMode() == TargetCalculationMode.DELTA_FROM_LIVE && live == null) {
            gateNotes.add("TARGET_TAG_MISSING_LIVE_VALUE");
            return null;
        }
        if (action.calculationMode() == TargetCalculationMode.OFFSET_FROM_SETPOINT
                && !setpoints.containsKey(action.targetTagCode())) {
            gateNotes.add("TARGET_SETPOINT_MISSING");
            return null;
        }
        TargetResult target = RecipeRuleEvaluationSupport.computeTarget(action, tag.dataType(), live, setpoints);
        if (target == null) {
            gateNotes.add("TARGET_NON_INTEGER_FOR_INT_TAG");
            return null;
        }
        if (!tag.writable()) {
            gateNotes.add("TARGET_TAG_NOT_WRITABLE");
        }
        if (tag.minValue() != null && target.numeric() < tag.minValue()) {
            gateNotes.add("TARGET_OUT_OF_TAG_BOUNDS");
        }
        if (tag.maxValue() != null && target.numeric() > tag.maxValue()) {
            gateNotes.add("TARGET_OUT_OF_TAG_BOUNDS");
        }
        Double delta = live == null ? null : target.numeric() - live;
        String calcMode = action.calculationMode() == null ? null : action.calculationMode().name();
        return new BacktestSimulatedActionDto(
                action.targetTagCode(), calcMode, target.stored(), delta, null, null);
    }

    private static void simulateRateAndStepLimits(
            RecipeRule rule,
            Instant time,
            BacktestSimulatedActionDto simulatedAction,
            Map<String, Double> lastGoodTagValues,
            Map<UUID, List<Instant>> autoFires,
            List<String> gateNotes) {
        if (simulatedAction == null || simulatedAction.targetTagCode() == null) {
            return;
        }
        Double live = lastGoodTagValues.get(simulatedAction.targetTagCode());
        if (live != null
                && rule.maxDeltaPerCommand() != null
                && simulatedAction.simulatedDelta() != null
                && Math.abs(simulatedAction.simulatedDelta()) > rule.maxDeltaPerCommand()) {
            gateNotes.add("WOULD_EXCEED_STEP_LIMIT");
        }
        List<Instant> prior = autoFires.getOrDefault(rule.id(), List.of());
        if (rule.maxAutoCommandsPerHour() != null) {
            Instant hourAgo = time.minus(Duration.ofHours(1));
            long count = prior.stream().filter(t -> !t.isBefore(hourAgo)).count();
            if (count >= rule.maxAutoCommandsPerHour()) {
                gateNotes.add("WOULD_EXCEED_HOURLY_RATE_CAP");
            }
        }
        if (rule.maxAutoCommandsPerBatch() != null && prior.size() >= rule.maxAutoCommandsPerBatch()) {
            gateNotes.add("WOULD_EXCEED_BATCH_RATE_CAP");
        }
    }
}
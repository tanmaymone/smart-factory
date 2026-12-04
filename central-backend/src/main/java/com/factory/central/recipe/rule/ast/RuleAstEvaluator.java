package com.factory.central.recipe.rule.ast;

import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

public final class RuleAstEvaluator {

    private RuleAstEvaluator() {}

    public static boolean evaluate(
            RuleCondition condition,
            String triggeringTag,
            Double triggeringValue,
            TagSignalSnapshot triggeringSnapshot,
            Map<String, TagSignalSnapshot> snapshots,
            Instant phaseEnteredAt,
            Instant sourceTimestamp,
            Map<String, Double> setpoints,
            double defaultMinR2) {
        return switch (condition) {
            case GroupCondition group -> evaluateGroup(group, triggeringTag, triggeringValue, triggeringSnapshot,
                    snapshots, phaseEnteredAt, sourceTimestamp, setpoints, defaultMinR2);
            case PredicateCondition pred -> evaluatePredicate(pred, triggeringTag, triggeringValue, triggeringSnapshot,
                    snapshots, phaseEnteredAt, sourceTimestamp, setpoints, defaultMinR2);
            case null -> false;
        };
    }

    private static boolean evaluateGroup(
            GroupCondition group,
            String triggeringTag,
            Double triggeringValue,
            TagSignalSnapshot triggeringSnapshot,
            Map<String, TagSignalSnapshot> snapshots,
            Instant phaseEnteredAt,
            Instant sourceTimestamp,
            Map<String, Double> setpoints,
            double defaultMinR2) {
        boolean any = "ANY".equalsIgnoreCase(group.type());
        if (group.conditions() == null || group.conditions().isEmpty()) {
            return false;
        }
        if (any) {
            for (RuleCondition child : group.conditions()) {
                if (evaluate(child, triggeringTag, triggeringValue, triggeringSnapshot, snapshots, phaseEnteredAt,
                        sourceTimestamp, setpoints, defaultMinR2)) {
                    return true;
                }
            }
            return false;
        }
        for (RuleCondition child : group.conditions()) {
            if (!evaluate(child, triggeringTag, triggeringValue, triggeringSnapshot, snapshots, phaseEnteredAt,
                    sourceTimestamp, setpoints, defaultMinR2)) {
                return false;
            }
        }
        return true;
    }

    private static boolean evaluatePredicate(
            PredicateCondition pred,
            String triggeringTag,
            Double triggeringValue,
            TagSignalSnapshot triggeringSnapshot,
            Map<String, TagSignalSnapshot> snapshots,
            Instant phaseEnteredAt,
            Instant sourceTimestamp,
            Map<String, Double> setpoints,
            double defaultMinR2) {
        return switch (pred.metric()) {
            case VALUE -> compareNumeric(
                    metricValue(triggeringTag, pred.tagCode(), triggeringValue, triggeringSnapshot, snapshots),
                    pred);
            case D1, D2 -> {
                TagSignalSnapshot snap = snapshotFor(pred.tagCode(), triggeringTag, triggeringSnapshot, snapshots);
                if (snap == null || !snap.valid()) {
                    yield false;
                }
                double minR2 = pred.minR2() != null ? pred.minR2() : defaultMinR2;
                if (snap.r2() == null || snap.r2() < minR2) {
                    yield false;
                }
                Double deriv = pred.metric() == SignalMetric.D1 ? snap.d1Value() : snap.d2Value();
                yield compareNumeric(deriv, pred);
            }
            case PHASE_ELAPSED_SEC -> {
                if (phaseEnteredAt == null || sourceTimestamp == null) {
                    yield false;
                }
                double elapsed = Duration.between(phaseEnteredAt, sourceTimestamp).toMillis() / 1000.0;
                yield compareNumeric(elapsed, pred);
            }
            case DELTA_FROM_SETPOINT -> {
                TagSignalSnapshot snap = snapshotFor(pred.tagCode(), triggeringTag, triggeringSnapshot, snapshots);
                Double value = metricValue(triggeringTag, pred.tagCode(), triggeringValue, snap, snapshots);
                if (value == null) {
                    yield false;
                }
                Double setpoint = setpoints == null ? null : setpoints.get(pred.tagCode());
                if (setpoint == null) {
                    yield false;
                }
                yield compareNumeric(value - setpoint, pred);
            }
        };
    }

    private static TagSignalSnapshot snapshotFor(
            String tagCode,
            String triggeringTag,
            TagSignalSnapshot triggeringSnapshot,
            Map<String, TagSignalSnapshot> snapshots) {
        if (tagCode != null && triggeringTag != null && tagCode.equalsIgnoreCase(triggeringTag)) {
            return triggeringSnapshot;
        }
        if (tagCode == null || snapshots == null) {
            return null;
        }
        return snapshots.get(tagCode);
    }

    private static Double metricValue(
            String triggeringTag,
            String tagCode,
            Double triggeringValue,
            TagSignalSnapshot triggeringSnapshot,
            Map<String, TagSignalSnapshot> snapshots) {
        if (tagCode != null && triggeringTag != null && tagCode.equalsIgnoreCase(triggeringTag)) {
            if (triggeringValue != null && Double.isFinite(triggeringValue)) {
                return triggeringValue;
            }
            return triggeringSnapshot == null ? null : triggeringSnapshot.filteredValue();
        }
        TagSignalSnapshot snap = snapshots == null || tagCode == null ? null : snapshots.get(tagCode);
        return snap == null ? null : snap.filteredValue();
    }

    private static boolean compareNumeric(Double value, PredicateCondition pred) {
        if (value == null || !Double.isFinite(value) || pred.operator() == null) {
            return false;
        }
        return switch (pred.operator()) {
            case GT -> pred.threshold() != null && value > pred.threshold();
            case GTE -> pred.threshold() != null && value >= pred.threshold();
            case LT -> pred.threshold() != null && value < pred.threshold();
            case LTE -> pred.threshold() != null && value <= pred.threshold();
            case BETWEEN -> pred.low() != null
                    && pred.high() != null
                    && value >= pred.low()
                    && value <= pred.high();
            case OUTSIDE -> pred.low() != null
                    && pred.high() != null
                    && (value < pred.low() || value > pred.high());
        };
    }
}
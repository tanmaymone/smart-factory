package com.factory.central.recipe.rule;

import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.recipe.rule.ast.TargetCalculationMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.LongNode;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RecipeRuleEvaluationSupport {

    private RecipeRuleEvaluationSupport() {}

    public record TargetResult(double numeric, String stored, JsonNode json) {}

    public static boolean ruleApplies(
            RecipeRule rule, UUID activePhaseId, String triggeringTagCode, RuleAstValidator astValidator) {
        if (rule.phaseId() != null && !rule.phaseId().equals(activePhaseId)) {
            return false;
        }
        List<String> refs = astValidator.referencedTagCodes(rule.condition());
        if (refs.stream().anyMatch(t -> t.equalsIgnoreCase(triggeringTagCode))) {
            return true;
        }
        return referencesPhaseElapsed(rule.condition());
    }

    public static boolean referencesPhaseElapsed(RuleCondition condition) {
        if (condition instanceof com.factory.central.recipe.rule.ast.PredicateCondition pred) {
            return pred.metric() == SignalMetric.PHASE_ELAPSED_SEC;
        }
        if (condition instanceof com.factory.central.recipe.rule.ast.GroupCondition group
                && group.conditions() != null) {
            for (RuleCondition child : group.conditions()) {
                if (referencesPhaseElapsed(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static Map<String, Double> setpointsForPhase(List<RecipePhase> phases, UUID phaseId) {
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

    public static TargetResult computeTarget(
            com.factory.central.recipe.rule.ast.RuleAction action,
            String tagDataType,
            Double liveTagValue,
            Map<String, Double> setpoints) {
        if (action == null || action.targetTagCode() == null || action.value() == null) {
            return null;
        }
        double target = action.value();
        if (action.calculationMode() == TargetCalculationMode.DELTA_FROM_LIVE) {
            if (liveTagValue == null) {
                return null;
            }
            target = liveTagValue + action.value();
        } else if (action.calculationMode() == TargetCalculationMode.OFFSET_FROM_SETPOINT) {
            Double sp = setpoints.get(action.targetTagCode());
            if (sp == null) {
                return null;
            }
            target = sp + action.value();
        }
        if ("INT".equalsIgnoreCase(tagDataType)) {
            long asLong = Math.round(target);
            if (Math.abs(target - asLong) > 1e-9) {
                return null;
            }
            return new TargetResult(asLong, Long.toString(asLong), new LongNode(asLong));
        }
        String stored = BigDecimal.valueOf(target).stripTrailingZeros().toPlainString();
        return new TargetResult(target, stored, new DecimalNode(BigDecimal.valueOf(target)));
    }
}
package com.factory.central.recipe.rule.ast;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class RuleAstValidator {

    private static final int MAX_GROUP_CHILDREN = 16;
    private static final int MAX_NESTING_DEPTH = 4;

    private final RecipeProperties properties;

    public RuleAstValidator(RecipeProperties properties) {
        this.properties = properties;
    }

    public List<String> referencedTagCodes(RuleCondition condition) {
        Set<String> tags = new HashSet<>();
        collectTags(condition, tags);
        return tags.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    public void validateCondition(RuleCondition condition) {
        if (condition == null) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_CONDITION_AST,
                    "Condition AST is required",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        validateConditionNode(condition, 1, "condition", fields);
        if (!fields.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_CONDITION_AST,
                    "Invalid condition AST",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    fields);
        }
    }

    public void validateAction(RuleAction action) {
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        if (action == null) {
            fields.add(field("action", "must not be null"));
            throwInvalidAction(fields);
        }
        if (action.targetTagCode() == null || action.targetTagCode().isBlank()) {
            fields.add(field("action.targetTagCode", "required"));
        }
        if (action.targetValue() == null || !Double.isFinite(action.targetValue())) {
            fields.add(field("action.targetValue", "required finite number"));
        }
        if (action.maxDeltaPerCommand() != null
                && (!Double.isFinite(action.maxDeltaPerCommand()) || action.maxDeltaPerCommand() <= 0)) {
            fields.add(field("action.maxDeltaPerCommand", "must be a positive finite number"));
        }
        if (!fields.isEmpty()) {
            throwInvalidAction(fields);
        }
    }

    public double effectiveMinR2(Double configured) {
        if (configured != null && Double.isFinite(configured)) {
            return Math.max(0, Math.min(1, configured));
        }
        return properties.getRule().getDefaultMinR2();
    }

    private void validateConditionNode(
            RuleCondition node, int depth, String path, List<RecipeErrorResponse.FieldErrorDetail> fields) {
        if (depth > MAX_NESTING_DEPTH) {
            fields.add(field(path, "nesting depth exceeds " + MAX_NESTING_DEPTH));
            return;
        }
        if (node instanceof GroupCondition group) {
            String type = group.type() == null ? "" : group.type().trim().toUpperCase(Locale.ROOT);
            if (!"ALL".equals(type) && !"ANY".equals(type)) {
                fields.add(field(path + ".type", "must be ALL or ANY"));
            }
            List<RuleCondition> children = group.conditions();
            if (children == null || children.isEmpty() || children.size() > MAX_GROUP_CHILDREN) {
                fields.add(field(path + ".conditions", "must contain 1..16 conditions"));
            } else {
                for (int i = 0; i < children.size(); i++) {
                    validateConditionNode(children.get(i), depth + 1, path + ".conditions[" + i + "]", fields);
                }
            }
        } else if (node instanceof PredicateCondition pred) {
            validatePredicate(pred, path, fields);
        } else if (node != null) {
            fields.add(field(path, "unknown condition node type"));
        } else {
            fields.add(field(path, "must not be null"));
        }
    }

    private void validatePredicate(
            PredicateCondition pred, String path, List<RecipeErrorResponse.FieldErrorDetail> fields) {
        if (pred.metric() == null) {
            fields.add(field(path + ".metric", "required"));
            return;
        }
        if (pred.tagCode() == null || pred.tagCode().isBlank()) {
            fields.add(field(path + ".tagCode", "required"));
        }
        if (pred.operator() == null) {
            fields.add(field(path + ".operator", "required"));
            return;
        }
        switch (pred.operator()) {
            case GT, GTE, LT, LTE -> {
                if (pred.threshold() == null || !Double.isFinite(pred.threshold())) {
                    fields.add(field(path + ".threshold", "required finite"));
                }
                if (pred.low() != null || pred.high() != null) {
                    fields.add(field(path + ".threshold", "low/high must be null for scalar operators"));
                }
            }
            case BETWEEN, OUTSIDE -> {
                if (pred.threshold() != null) {
                    fields.add(field(path + ".threshold", "must be null for BETWEEN/OUTSIDE"));
                }
                if (pred.low() == null
                        || pred.high() == null
                        || !Double.isFinite(pred.low())
                        || !Double.isFinite(pred.high())
                        || pred.low() > pred.high()) {
                    fields.add(field(path + ".low", "finite low <= high required"));
                }
            }
        }
        if (pred.minR2() != null) {
            if (!Double.isFinite(pred.minR2()) || pred.minR2() < 0 || pred.minR2() > 1) {
                fields.add(field(path + ".minR2", "must be in [0,1]"));
            } else if (pred.metric() != SignalMetric.D1 && pred.metric() != SignalMetric.D2) {
                fields.add(field(path + ".minR2", "valid only for D1/D2"));
            }
        }
    }

    private static void collectTags(RuleCondition node, Set<String> tags) {
        if (node instanceof GroupCondition group && group.conditions() != null) {
            for (RuleCondition child : group.conditions()) {
                collectTags(child, tags);
            }
        } else if (node instanceof PredicateCondition pred) {
            if (pred.tagCode() != null && !pred.tagCode().isBlank()) {
                tags.add(pred.tagCode().trim());
            }
        }
    }

    private static RecipeErrorResponse.FieldErrorDetail field(String name, String message) {
        return new RecipeErrorResponse.FieldErrorDetail(name, message);
    }

    private static void throwInvalidAction(List<RecipeErrorResponse.FieldErrorDetail> fields) {
        throw new RecipeException(
                RecipeErrorCode.INVALID_ACTION, "Invalid recipe action", HttpStatus.UNPROCESSABLE_ENTITY, fields);
    }
}

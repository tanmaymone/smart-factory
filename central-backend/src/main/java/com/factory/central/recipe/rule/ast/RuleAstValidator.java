package com.factory.central.recipe.rule.ast;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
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
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        validateConditionNode(condition, 1, "condition", fields);
        if (!fields.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_RULE_AST, "Invalid rule condition AST", HttpStatus.UNPROCESSABLE_ENTITY, fields);
        }
    }

    public void validateAction(
            RuleExecutionMode mode,
            RuleAction action,
            String siteId,
            String lineId,
            RegistryScopeLookup scopeLookup,
            List<String> phaseAllowedManipulated) {
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        if (action == null) {
            fields.add(field("action", "must not be null"));
            throwInvalidAction(fields);
        }
        switch (mode) {
            case SHADOW, ALERT -> {
                if (action.targetTagCode() != null && !action.targetTagCode().isBlank()) {
                    fields.add(field("action.targetTagCode", "must be null for " + mode));
                }
            }
            case PROPOSE_COMMAND, AUTO_COMMAND -> {
                if (action.targetTagCode() == null || action.targetTagCode().isBlank()) {
                    fields.add(field("action.targetTagCode", "required"));
                }
                if (action.calculationMode() == null) {
                    fields.add(field("action.calculationMode", "required"));
                }
                if (action.value() == null || !Double.isFinite(action.value())) {
                    fields.add(field("action.value", "required finite number"));
                }
                if (action.reasonTemplate() == null || action.reasonTemplate().isBlank()) {
                    fields.add(field("action.reasonTemplate", "required"));
                } else if (action.reasonTemplate().length() > 500) {
                    fields.add(field("action.reasonTemplate", "max 500 characters"));
                }
                if (action.proposalTtlSeconds() != null) {
                    int ttl = action.proposalTtlSeconds();
                    if (ttl < 15 || ttl > 3600) {
                        fields.add(field("action.proposalTtlSeconds", "must be between 15 and 3600"));
                    }
                }
                if (action.targetTagCode() != null && !action.targetTagCode().isBlank()) {
                    LineTagInfo tag =
                            scopeLookup.findLineTagByCode(siteId, lineId, action.targetTagCode().trim()).orElse(null);
                    if (tag == null) {
                        fields.add(field("action.targetTagCode", "tag not found"));
                    } else if (!isNumeric(tag)) {
                        fields.add(field("action.targetTagCode", "tag must be FLOAT or INT"));
                    } else if ("INT".equalsIgnoreCase(tag.dataType())) {
                        if (action.value() != null && action.value() % 1 != 0) {
                            fields.add(field("action.value", "must be integral for INT tag"));
                        }
                    }
                    if (phaseAllowedManipulated != null
                            && !phaseAllowedManipulated.isEmpty()
                            && tag != null
                            && phaseAllowedManipulated.stream()
                                    .noneMatch(t -> t.equalsIgnoreCase(tag.tagCode()))) {
                        fields.add(field("action.targetTagCode", "not in phase allowedManipulatedTags"));
                    }
                }
            }
        }
        if (mode == RuleExecutionMode.ALERT && action.alertMessage() != null && action.alertMessage().length() > 500) {
            fields.add(field("action.alertMessage", "max 500 characters"));
        }
        if (!fields.isEmpty()) {
            throwInvalidAction(fields);
        }
    }

  public void validateAutoLimits(Double maxDelta, Integer maxHour, Integer maxBatch, RuleExecutionMode mode) {
        if (mode != RuleExecutionMode.AUTO_COMMAND) {
            return;
        }
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        if (maxDelta == null || maxDelta <= 0 || !Double.isFinite(maxDelta)) {
            fields.add(field("maxDeltaPerCommand", "required positive finite for AUTO_COMMAND"));
        }
        if (maxHour == null || maxHour < 1) {
            fields.add(field("maxAutoCommandsPerHour", "required >= 1 for AUTO_COMMAND"));
        }
        if (maxBatch == null || maxBatch < 1) {
            fields.add(field("maxAutoCommandsPerBatch", "required >= 1 for AUTO_COMMAND"));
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
        if (pred.metric() == SignalMetric.PHASE_ELAPSED_SEC) {
            if (pred.tagCode() != null && !pred.tagCode().isBlank()) {
                fields.add(field(path + ".tagCode", "must be null for PHASE_ELAPSED_SEC"));
            }
        } else if (pred.tagCode() == null || pred.tagCode().isBlank()) {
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
                        || pred.low() >= pred.high()) {
                    fields.add(field(path + ".low", "finite low < high required"));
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

    private static boolean isNumeric(LineTagInfo tag) {
        String dt = tag.dataType();
        return "FLOAT".equalsIgnoreCase(dt) || "INT".equalsIgnoreCase(dt);
    }

    private static RecipeErrorResponse.FieldErrorDetail field(String name, String message) {
        return new RecipeErrorResponse.FieldErrorDetail(name, message);
    }

    private static void throwInvalidAction(List<RecipeErrorResponse.FieldErrorDetail> fields) {
        throw new RecipeException(
                RecipeErrorCode.INVALID_RULE_ACTION, "Invalid rule action", HttpStatus.UNPROCESSABLE_ENTITY, fields);
    }
}
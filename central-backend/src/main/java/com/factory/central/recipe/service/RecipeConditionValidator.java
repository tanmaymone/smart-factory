package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class RecipeConditionValidator {

    private final RuleAstValidator astValidator;
    private final RegistryScopeLookup scopeLookup;

    public RecipeConditionValidator(RuleAstValidator astValidator, RegistryScopeLookup scopeLookup) {
        this.astValidator = astValidator;
        this.scopeLookup = scopeLookup;
    }

    public void validateDraftPayload(String siteId, String lineId, RuleCondition condition, RuleAction action) {
        if (condition != null) {
            astValidator.validateCondition(condition);
            requireNumericActiveTags(siteId, lineId, condition, false);
        }
        if (action != null) {
            astValidator.validateAction(action);
            requireActionTag(siteId, lineId, action, false);
        }
    }

    public void validateForApproveOrLive(String siteId, String lineId, RuleCondition condition, RuleAction action) {
        if (condition == null) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_CONDITION_AST,
                    "Condition AST is required",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (action == null) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_ACTION, "Action is required", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        astValidator.validateCondition(condition);
        astValidator.validateAction(action);
        requireNumericActiveTags(siteId, lineId, condition, true);
        requireActionTag(siteId, lineId, action, true);
    }

    private void requireNumericActiveTags(String siteId, String lineId, RuleCondition condition, boolean requireActive) {
        for (String tagCode : astValidator.referencedTagCodes(condition)) {
            LineTagInfo tag = requireTag(siteId, lineId, tagCode, RecipeErrorCode.INVALID_CONDITION_AST);
            if (!isNumeric(tag)) {
                throw new RecipeException(
                        RecipeErrorCode.INVALID_CONDITION_AST,
                        "Condition tag must be FLOAT or INT: " + tagCode,
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            if (requireActive && tag.lifecycle() != RegistryLifecycle.ACTIVE) {
                throw new RecipeException(
                        RecipeErrorCode.TAG_NOT_ACTIVE,
                        "Condition tag is not ACTIVE: " + tagCode,
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
        }
    }

    private void requireActionTag(String siteId, String lineId, RuleAction action, boolean requireLiveGates) {
        LineTagInfo tag = requireTag(siteId, lineId, action.targetTagCode(), RecipeErrorCode.INVALID_ACTION);
        if (!isNumeric(tag)) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_ACTION,
                    "Target tag must be FLOAT or INT: " + action.targetTagCode(),
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if ("INT".equalsIgnoreCase(tag.dataType())
                && action.targetValue() != null
                && action.targetValue() % 1 != 0) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_ACTION,
                    "INT target requires a whole number",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (tag.minValue() != null && action.targetValue() < tag.minValue()
                || tag.maxValue() != null && action.targetValue() > tag.maxValue()) {
            throw new RecipeException(
                    RecipeErrorCode.ACTION_VALUE_OUT_OF_BOUNDS,
                    "Target value is outside tag bounds",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (requireLiveGates) {
            if (tag.lifecycle() != RegistryLifecycle.ACTIVE) {
                throw new RecipeException(
                        RecipeErrorCode.TAG_NOT_ACTIVE,
                        "Target tag is not ACTIVE: " + action.targetTagCode(),
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            if (!tag.writable()) {
                throw new RecipeException(
                        RecipeErrorCode.TAG_NOT_WRITABLE,
                        "Target tag is not writable: " + action.targetTagCode(),
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            if (tag.critical()) {
                throw new RecipeException(
                        RecipeErrorCode.CRITICAL_TAG_AUTO_FORBIDDEN,
                        "Critical tags cannot be written by Live recipes",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
        }
    }

    private LineTagInfo requireTag(String siteId, String lineId, String tagCode, String missingCode) {
        return scopeLookup
                .findLineTagByCode(siteId, lineId, tagCode)
                .orElseThrow(() -> new RecipeException(
                        missingCode,
                        "Tag not found on recipe line: " + tagCode,
                        HttpStatus.UNPROCESSABLE_ENTITY));
    }

    static boolean isNumeric(LineTagInfo tag) {
        String dt = tag.dataType();
        return "FLOAT".equalsIgnoreCase(dt) || "INT".equalsIgnoreCase(dt);
    }
}

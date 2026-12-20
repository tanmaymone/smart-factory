package com.factory.central.recipe.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.rule.ast.GroupCondition;
import com.factory.central.recipe.rule.ast.PredicateCondition;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class RecipeVersionCanonicalHash {

    private final ObjectMapper objectMapper;

    public RecipeVersionCanonicalHash(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String compute(Recipe recipe, RecipeVersion version) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("recipeId", recipe.id().toString());
        root.put("siteId", recipe.siteId());
        root.put("lineId", recipe.lineId());
        root.put("recipeCode", recipe.code());
        root.put("versionNumber", version.versionNumber());
        root.put("condition", canonicalCondition(version.condition()));
        root.put("action", canonicalAction(version.action()));
        root.put("dwellSeconds", version.dwellSeconds());
        root.put("cooldownSeconds", version.cooldownSeconds());
        root.put(
                "maxDeltaPerCommand",
                version.action() == null ? null : numberPlain(version.action().maxDeltaPerCommand()));
        try {
            String canonical = objectMapper.writeValueAsString(root);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Canonical JSON failed", ex);
        }
    }

    private static Object canonicalCondition(RuleCondition condition) {
        if (condition == null) {
            return null;
        }
        if (condition instanceof GroupCondition group) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", group.type());
            List<Object> children = new ArrayList<>();
            if (group.conditions() != null) {
                for (RuleCondition child : group.conditions()) {
                    children.add(canonicalCondition(child));
                }
            }
            m.put("conditions", children);
            return m;
        }
        if (condition instanceof PredicateCondition pred) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", "PREDICATE");
            m.put("metric", pred.metric() == null ? null : pred.metric().name());
            m.put("tagCode", pred.tagCode());
            m.put("operator", pred.operator() == null ? null : pred.operator().name());
            m.put("threshold", numberPlain(pred.threshold()));
            m.put("low", numberPlain(pred.low()));
            m.put("high", numberPlain(pred.high()));
            m.put("minR2", numberPlain(pred.minR2()));
            return m;
        }
        return null;
    }

    private static Object canonicalAction(RuleAction action) {
        if (action == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("targetTagCode", action.targetTagCode());
        m.put("targetValue", numberPlain(action.targetValue()));
        m.put("maxDeltaPerCommand", numberPlain(action.maxDeltaPerCommand()));
        return m;
    }

    private static Object numberPlain(Double value) {
        if (value == null) {
            return null;
        }
        return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
    }
}

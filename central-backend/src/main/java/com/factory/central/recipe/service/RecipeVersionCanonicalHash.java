package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.CqaSpec;
import com.factory.central.recipe.domain.FailureModeSpec;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

@Component
public class RecipeVersionCanonicalHash {

    private final ObjectMapper objectMapper;

    public RecipeVersionCanonicalHash(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String compute(Recipe recipe, RecipeVersion version, List<RecipePhase> phases) {
        return compute(recipe, version, phases, List.of());
    }

    public String compute(Recipe recipe, RecipeVersion version, List<RecipePhase> phases, List<RecipeRule> rules) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("recipeId", recipe.id().toString());
        root.put("siteId", recipe.siteId());
        root.put("lineId", recipe.lineId());
        root.put("recipeCode", recipe.code());
        root.put("versionNumber", version.versionNumber());
        root.put("productFamily", version.productFamily());
        root.put("cqa", canonicalCqa(version.cqa()));
        root.put("failureModes", canonicalFailureModes(version.failureModes()));
        root.put("phases", canonicalPhases(phases));
        root.put("rules", canonicalRules(rules));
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

    private static List<Map<String, Object>> canonicalCqa(List<CqaSpec> items) {
        List<CqaSpec> sorted = new ArrayList<>(items == null ? List.of() : items);
        sorted.sort(Comparator.comparing(CqaSpec::metric, Comparator.nullsLast(String::compareTo))
                .thenComparing(CqaSpec::unit, Comparator.nullsLast(String::compareTo)));
        List<Map<String, Object>> out = new ArrayList<>(sorted.size());
        for (CqaSpec c : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("metric", c.metric());
            m.put("unit", c.unit());
            m.put("targetMin", numberPlain(c.targetMin()));
            m.put("targetMax", numberPlain(c.targetMax()));
            m.put("notes", c.notes());
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> canonicalFailureModes(List<FailureModeSpec> items) {
        List<FailureModeSpec> sorted = new ArrayList<>(items == null ? List.of() : items);
        sorted.sort(Comparator.comparing(FailureModeSpec::code, Comparator.nullsLast(String::compareTo))
                .thenComparing(FailureModeSpec::symptom, Comparator.nullsLast(String::compareTo)));
        List<Map<String, Object>> out = new ArrayList<>(sorted.size());
        for (FailureModeSpec f : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", f.code());
            m.put("symptom", f.symptom());
            m.put("likelyCause", f.likelyCause());
            m.put("mitigation", f.mitigation());
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> canonicalPhases(List<RecipePhase> phases) {
        List<RecipePhase> sorted = new ArrayList<>(phases == null ? List.of() : phases);
        sorted.sort(Comparator.comparingInt(RecipePhase::sequenceOrder));
        List<Map<String, Object>> out = new ArrayList<>(sorted.size());
        for (RecipePhase p : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sequenceOrder", p.sequenceOrder());
            m.put("phaseCode", p.phaseCode());
            m.put("name", p.name());
            m.put("phaseObjective", p.phaseObjective());
            m.put("entryCriteria", p.entryCriteria());
            m.put("exitCriteria", p.exitCriteria());
            m.put("targetDurationSec", p.targetDurationSec());
            m.put("maxDurationSec", p.maxDurationSec());
            m.put("targetSetpoints", canonicalSetpoints(p.targetSetpoints()));
            TreeSet<String> tags = new TreeSet<>();
            if (p.allowedManipulatedTags() != null) {
                p.allowedManipulatedTags().stream().filter(t -> t != null && !t.isBlank()).forEach(tags::add);
            }
            m.put("allowedManipulatedTags", List.copyOf(tags));
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> canonicalSetpoints(List<TargetSetpoint> setpoints) {
        List<TargetSetpoint> sorted = new ArrayList<>(setpoints == null ? List.of() : setpoints);
        sorted.sort(Comparator.comparing(TargetSetpoint::tagCode, Comparator.nullsLast(String::compareTo)));
        List<Map<String, Object>> out = new ArrayList<>(sorted.size());
        for (TargetSetpoint s : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tagCode", s.tagCode());
            m.put("targetValue", numberPlain(s.targetValue()));
            m.put("tolerance", numberPlain(s.tolerance()));
            m.put("unit", s.unit());
            out.add(m);
        }
        return out;
    }

    private static Object numberPlain(Double value) {
        if (value == null) {
            return null;
        }
        return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
    }

    private static List<Map<String, Object>> canonicalRules(List<RecipeRule> rules) {
        List<RecipeRule> sorted = new ArrayList<>(rules == null ? List.of() : rules);
        sorted.sort(Comparator.comparing(RecipeRule::ruleKey, Comparator.nullsLast(String::compareTo)));
        List<Map<String, Object>> out = new ArrayList<>(sorted.size());
        for (RecipeRule rule : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ruleKey", rule.ruleKey());
            m.put("executionMode", rule.executionMode() == null ? null : rule.executionMode().name());
            m.put("dwellSeconds", rule.dwellSeconds());
            m.put("cooldownSeconds", rule.cooldownSeconds());
            m.put("priority", rule.priority());
            m.put("enabled", rule.enabled());
            out.add(m);
        }
        return out;
    }
}
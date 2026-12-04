package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.persistence.TagProcessSemanticsJdbcRepository;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RecipeTrackedTagResolver {

    private final RegistryScopeLookup scopeLookup;
    private final TagProcessSemanticsJdbcRepository semanticsRepository;
    private final RecipeProperties properties;
    private final RuleAstValidator astValidator;

    public RecipeTrackedTagResolver(
            RegistryScopeLookup scopeLookup,
            TagProcessSemanticsJdbcRepository semanticsRepository,
            RecipeProperties properties,
            RuleAstValidator astValidator) {
        this.scopeLookup = scopeLookup;
        this.semanticsRepository = semanticsRepository;
        this.properties = properties;
        this.astValidator = astValidator;
    }

    public List<TrackedTag> resolve(String siteId, String lineId, List<RecipePhase> phases) {
        return resolve(siteId, lineId, phases, List.of());
    }

    public List<TrackedTag> resolve(String siteId, String lineId, List<RecipePhase> phases, List<RecipeRule> rules) {
        Set<String> codes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> seeds = new LinkedHashSet<>();
        if (phases != null) {
            for (RecipePhase phase : phases) {
                if (phase.targetSetpoints() != null) {
                    for (TargetSetpoint sp : phase.targetSetpoints()) {
                        if (sp.tagCode() != null && !sp.tagCode().isBlank()) {
                            codes.add(sp.tagCode().trim());
                            seeds.add(sp.tagCode().trim());
                        }
                    }
                }
                if (phase.allowedManipulatedTags() != null) {
                    for (String t : phase.allowedManipulatedTags()) {
                        if (t != null && !t.isBlank()) {
                            codes.add(t.trim());
                            seeds.add(t.trim());
                        }
                    }
                }
            }
        }
        semanticsRepository.listByLine(siteId, lineId).stream()
                .filter(sem -> seeds.contains(sem.tagCode()))
                .forEach(sem -> sem.controlEffects().forEach(ce -> {
                    if (ce.targetTagCode() != null && !ce.targetTagCode().isBlank()) {
                        codes.add(ce.targetTagCode().trim());
                    }
                }));
        if (rules != null) {
            for (RecipeRule rule : rules) {
                astValidator.referencedTagCodes(rule.condition()).forEach(codes::add);
                if (rule.action() != null && rule.action().targetTagCode() != null) {
                    codes.add(rule.action().targetTagCode().trim());
                }
            }
        }

        int cap = properties.getSignal().getMaxTrackedTagsPerBatch();
        List<TrackedTag> tracked = codes.stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .map(code -> scopeLookup.findLineTagByCode(siteId, lineId, code).orElse(null))
                .filter(tag -> tag != null && isNumeric(tag))
                .limit(cap)
                .map(RecipeTrackedTagResolver::toTracked)
                .toList();
        return tracked;
    }

    private static boolean isNumeric(LineTagInfo tag) {
        String dt = tag.dataType();
        return "FLOAT".equalsIgnoreCase(dt) || "INT".equalsIgnoreCase(dt);
    }

    private static TrackedTag toTracked(LineTagInfo tag) {
        return new TrackedTag(tag.tagCode(), tag.unit(), tag.deadband());
    }

    public record TrackedTag(String tagCode, String unit, double deadband) {}
}
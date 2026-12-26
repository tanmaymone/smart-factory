package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.recipe.web.dto.RecipeDtos.SignalCompatibilityWarningDto;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

@Component
public class DeadbandCompatibilityEvaluator {

    private final RegistryScopeLookup scopeLookup;
    private final RecipeProperties properties;
    private final RuleAstValidator astValidator;

    public DeadbandCompatibilityEvaluator(
            RegistryScopeLookup scopeLookup, RecipeProperties properties, RuleAstValidator astValidator) {
        this.scopeLookup = scopeLookup;
        this.properties = properties;
        this.astValidator = astValidator;
    }

    public List<SignalCompatibilityWarningDto> evaluate(String siteId, String lineId, RuleCondition condition) {
        if (condition == null || !usesDerivative(condition)) {
            return List.of();
        }
        RecipeProperties.Signal signal = properties.getSignal();
        int windowSec = signal.getWindowSec();
        int nMin = signal.getMinSamplesQuadratic();
        Set<String> tagCodes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        astValidator.referencedTagCodes(condition).forEach(tagCodes::add);
        List<SignalCompatibilityWarningDto> warnings = new ArrayList<>();
        for (String tagCode : tagCodes) {
            LineTagInfo tag = scopeLookup.findLineTagByCode(siteId, lineId, tagCode).orElse(null);
            if (tag == null || !isNumeric(tag) || tag.deadband() <= 0) {
                continue;
            }
            double deadband = tag.deadband();
            double minResolvableD1 = (nMin * deadband) / (double) windowSec;
            double minResolvableD2 = (8.0 * deadband) / (double) (windowSec * windowSec);
            if (tag.minValue() != null && tag.maxValue() != null && tag.maxValue() > tag.minValue()) {
                double span = tag.maxValue() - tag.minValue();
                double ratio = deadband / span;
                if (ratio > signal.getDeadbandWarningSpanRatio()) {
                    double recommended = span * signal.getDeadbandWarningSpanRatio();
                    warnings.add(new SignalCompatibilityWarningDto(
                            "DEADBAND_WINDOW_COARSE",
                            tagCode,
                            deadband,
                            recommended,
                            windowSec,
                            minResolvableD1,
                            minResolvableD2,
                            "Deadband exceeds "
                                    + (signal.getDeadbandWarningSpanRatio() * 100)
                                    + "% of tag span; recommend deadband <= "
                                    + recommended));
                    continue;
                }
            }
            if (minResolvableD1 > signal.getDeadbandWarningMaxMinD1()) {
                warnings.add(new SignalCompatibilityWarningDto(
                        "DEADBAND_WINDOW_COARSE",
                        tagCode,
                        deadband,
                        null,
                        windowSec,
                        minResolvableD1,
                        minResolvableD2,
                        "Deadband too coarse for derivative window; reduce deadband or increase windowSec"));
            }
        }
        return List.copyOf(warnings);
    }

    private static boolean usesDerivative(RuleCondition condition) {
        if (condition instanceof com.factory.central.recipe.rule.ast.GroupCondition group
                && group.conditions() != null) {
            for (RuleCondition child : group.conditions()) {
                if (usesDerivative(child)) {
                    return true;
                }
            }
            return false;
        }
        if (condition instanceof com.factory.central.recipe.rule.ast.PredicateCondition pred) {
            return pred.metric() == SignalMetric.D1 || pred.metric() == SignalMetric.D2;
        }
        return false;
    }

    private static boolean isNumeric(LineTagInfo tag) {
        return "FLOAT".equalsIgnoreCase(tag.dataType()) || "INT".equalsIgnoreCase(tag.dataType());
    }
}

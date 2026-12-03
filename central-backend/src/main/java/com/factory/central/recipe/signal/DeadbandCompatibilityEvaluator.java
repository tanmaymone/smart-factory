package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.web.dto.RecipeDtos.SignalCompatibilityWarningDto;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

@Component
public class DeadbandCompatibilityEvaluator {

    private final RegistryScopeLookup scopeLookup;
    private final RecipeProperties properties;

    public DeadbandCompatibilityEvaluator(RegistryScopeLookup scopeLookup, RecipeProperties properties) {
        this.scopeLookup = scopeLookup;
        this.properties = properties;
    }

    public List<SignalCompatibilityWarningDto> evaluate(
            String siteId, String lineId, List<RecipePhase> phases) {
        if (phases == null || phases.isEmpty()) {
            return List.of();
        }
        RecipeProperties.Signal signal = properties.getSignal();
        int windowSec = signal.getWindowSec();
        int nMin = signal.getMinSamplesQuadratic();
        Map<String, Double> tightestTolerance = new HashMap<>();
        Set<String> tagCodes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (RecipePhase phase : phases) {
            collectTags(phase, tagCodes);
            if (phase.targetSetpoints() != null) {
                for (TargetSetpoint sp : phase.targetSetpoints()) {
                    if (sp.tagCode() == null || sp.tolerance() == null || sp.tolerance() <= 0) {
                        continue;
                    }
                    tightestTolerance.merge(sp.tagCode().trim(), sp.tolerance(), Math::min);
                }
            }
        }
        List<SignalCompatibilityWarningDto> warnings = new ArrayList<>();
        for (String tagCode : tagCodes) {
            LineTagInfo tag = scopeLookup.findLineTagByCode(siteId, lineId, tagCode).orElse(null);
            if (tag == null || !isNumeric(tag) || tag.deadband() <= 0) {
                continue;
            }
            double deadband = tag.deadband();
            double minResolvableD1 = (nMin * deadband) / (double) windowSec;
            double minResolvableD2 = (8.0 * deadband) / (double) (windowSec * windowSec);

            if (tag.minValue() != null
                    && tag.maxValue() != null
                    && tag.maxValue() > tag.minValue()) {
                double span = tag.maxValue() - tag.minValue();
                double ratio = deadband / span;
                if (ratio > signal.getDeadbandWarningSpanRatio()) {
                    double recommended = span * signal.getDeadbandWarningSpanRatio();
                    warnings.add(new SignalCompatibilityWarningDto(
                            "DEADBAND_COARSE_FOR_SPAN",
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
                }
            }
            Double tolerance = tightestTolerance.get(tagCode);
            if (tolerance != null && deadband > tolerance * signal.getDeadbandWarningToleranceRatio()) {
                double recommended = tolerance * signal.getDeadbandWarningToleranceRatio();
                warnings.add(new SignalCompatibilityWarningDto(
                        "DEADBAND_EXCEEDS_TOLERANCE_RATIO",
                        tagCode,
                        deadband,
                        recommended,
                        windowSec,
                        minResolvableD1,
                        minResolvableD2,
                        "Deadband exceeds "
                                + (signal.getDeadbandWarningToleranceRatio() * 100)
                                + "% of setpoint tolerance; recommend deadband <= "
                                + recommended));
            }
            boolean spanWarned = warnings.stream().anyMatch(w -> w.tagCode().equalsIgnoreCase(tagCode));
            if (!spanWarned
                    && (tag.minValue() == null || tag.maxValue() == null || tag.maxValue() <= tag.minValue())
                    && tolerance == null
                    && minResolvableD1 > signal.getDeadbandWarningMaxMinD1()) {
                warnings.add(new SignalCompatibilityWarningDto(
                        "DEADBAND_COARSE_FOR_WINDOW",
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

    private static void collectTags(RecipePhase phase, Set<String> tagCodes) {
        if (phase.targetSetpoints() != null) {
            for (TargetSetpoint sp : phase.targetSetpoints()) {
                if (sp.tagCode() != null && !sp.tagCode().isBlank()) {
                    tagCodes.add(sp.tagCode().trim());
                }
            }
        }
        if (phase.allowedManipulatedTags() != null) {
            for (String t : phase.allowedManipulatedTags()) {
                if (t != null && !t.isBlank()) {
                    tagCodes.add(t.trim());
                }
            }
        }
    }

    private static boolean isNumeric(LineTagInfo tag) {
        return "FLOAT".equalsIgnoreCase(tag.dataType()) || "INT".equalsIgnoreCase(tag.dataType());
    }
}
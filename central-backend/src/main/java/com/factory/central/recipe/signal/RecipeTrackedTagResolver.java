package com.factory.central.recipe.signal;

import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

@Component
public class RecipeTrackedTagResolver {

    private final RegistryScopeLookup scopeLookup;
    private final RuleAstValidator astValidator;

    public RecipeTrackedTagResolver(RegistryScopeLookup scopeLookup, RuleAstValidator astValidator) {
        this.scopeLookup = scopeLookup;
        this.astValidator = astValidator;
    }

    public List<TrackedTag> resolve(String siteId, String lineId, List<RecipeVersion> liveVersions) {
        Set<String> codes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (liveVersions != null) {
            for (RecipeVersion version : liveVersions) {
                if (version.condition() != null) {
                    astValidator.referencedTagCodes(version.condition()).forEach(codes::add);
                }
                if (version.action() != null && version.action().targetTagCode() != null) {
                    codes.add(version.action().targetTagCode().trim());
                }
            }
        }
        List<TrackedTag> tracked = new ArrayList<>();
        for (String code : codes) {
            LineTagInfo tag = scopeLookup.findLineTagByCode(siteId, lineId, code).orElse(null);
            if (tag != null && isNumeric(tag)) {
                tracked.add(new TrackedTag(tag.tagCode(), tag.unit(), tag.deadband()));
            }
        }
        return List.copyOf(tracked);
    }

    private static boolean isNumeric(LineTagInfo tag) {
        String dt = tag.dataType();
        return "FLOAT".equalsIgnoreCase(dt) || "INT".equalsIgnoreCase(dt);
    }

    public record TrackedTag(String tagCode, String unit, double deadband) {}
}

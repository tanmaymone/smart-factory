package com.factory.central.hmi.ast;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class HmiReferencedTagExtractor {

    private HmiReferencedTagExtractor() {}

    public static List<String> extract(List<HmiElement> elements) {
        Set<String> tags = new LinkedHashSet<>();
        if (elements == null) {
            return List.of();
        }
        for (HmiElement el : elements) {
            collectFromElement(el, tags);
        }
        return tags.stream().sorted().toList();
    }

    private static void collectFromElement(HmiElement el, Set<String> tags) {
        addIfPresent(tags, tagFromElement(el));
        addIfPresent(tags, flowTagFromElement(el));
        if (el.rules() != null) {
            for (HmiAnimRule rule : el.rules()) {
                addIfPresent(tags, rule == null ? null : rule.tagCode());
            }
        }
        collectFromClick(el.click(), tags);
    }

    private static void collectFromClick(HmiClick click, Set<String> tags) {
        if (click == null) {
            return;
        }
        switch (click) {
            case ClickOpenWriteModal c -> addIfPresent(tags, c.tagCode());
            case ClickOpenTagTrend c -> addIfPresent(tags, c.tagCode());
            default -> {}
        }
    }

    private static String tagFromElement(HmiElement el) {
        return switch (el) {
            case IoFieldElement e -> e.tagCode();
            case TankLevelElement e -> e.tagCode();
            case SymbolElement e -> e.tagCode();
            case StatusLampElement e -> e.tagCode();
            case MiniSparklineElement e -> e.tagCode();
            case WriteFieldElement e -> e.tagCode();
            default -> null;
        };
    }

    private static String flowTagFromElement(HmiElement el) {
        if (el instanceof PipeElement p) {
            return p.flowTagCode();
        }
        return null;
    }

    private static void addIfPresent(Set<String> tags, String code) {
        if (code != null && !code.isBlank()) {
            tags.add(code.trim());
        }
    }
}
package com.factory.central.recipe;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class RecipeMetrics {

    private final MeterRegistry meterRegistry;

    public RecipeMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordWindowReset(String siteId, String lineId, String reason) {
        meterRegistry
                .counter(
                        "recipe.derivative.window.resets",
                        "site_id",
                        normalize(siteId),
                        "line_id",
                        normalize(lineId),
                        "reason",
                        normalizeReason(reason))
                .increment();
    }

    public void recordRuleTrigger(String siteId, String lineId, String mode, String outcome) {
        meterRegistry
                .counter(
                        "recipe.rule.triggers",
                        "site_id",
                        normalize(siteId),
                        "line_id",
                        normalize(lineId),
                        "mode",
                        normalize(mode),
                        "outcome",
                        normalize(outcome))
                .increment();
    }

    public void recordAutoCircuitTrip(String siteId, String lineId) {
        meterRegistry
                .counter("recipe.auto.circuit.trips", "site_id", normalize(siteId), "line_id", normalize(lineId))
                .increment();
    }

    static String normalizeReason(String resetReason) {
        if (resetReason == null || resetReason.isBlank()) {
            return "UNKNOWN";
        }
        if (resetReason.startsWith("QUALITY_BAD")) {
            return "QUALITY_BAD";
        }
        if (resetReason.startsWith("QUALITY_UNCERTAIN")) {
            return "QUALITY_UNCERTAIN";
        }
        if (resetReason.startsWith("QUALITY_")) {
            return "QUALITY_OTHER";
        }
        return switch (resetReason) {
            case "NON_FINITE_VALUE" -> "NON_FINITE";
            case "MAX_GAP_EXCEEDED" -> "MAX_GAP";
            case "ILL_CONDITIONED_WINDOW" -> "ILL_CONDITIONED";
            case "TAG_NOT_ACTIVE" -> "TAG_DEMOTED";
            default -> {
                if (resetReason.startsWith("EDGE_")) {
                    yield "EDGE_NOT_ONLINE";
                }
                if (resetReason.contains("STALE")) {
                    yield "TAG_STALE";
                }
                if ("SCOPE_DEMOTED".equals(resetReason)) {
                    yield "SCOPE_DEMOTED";
                }
                yield resetReason.length() > 32 ? resetReason.substring(0, 32) : resetReason;
            }
        };
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? "unknown" : value.trim();
    }
}
package com.factory.central.stream;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecipeStreamEvent(
        String eventType,
        String siteId,
        String lineId,
        UUID recipeId,
        UUID recipeVersionId,
        Boolean live,
        String notLiveReason,
        String outcome,
        UUID commandId,
        Instant capturedAt,
        List<SignalSummary> signals,
        String recipeCode,
        String detail) {

    public static final class EventType {
        public static final String LIVE_CHANGED = "LIVE_CHANGED";
        public static final String EXECUTION = "EXECUTION";
        public static final String CIRCUIT_TRIPPED = "CIRCUIT_TRIPPED";
        public static final String INTERVENTION_REQUIRED = "INTERVENTION_REQUIRED";
        public static final String SIGNAL_UPDATE = "SIGNAL_UPDATE";

        private EventType() {}
    }

    public record SignalSummary(
            String tagCode,
            String status,
            Double value,
            Double d1,
            Double d2,
            Double r2,
            int sampleCount,
            int windowSec,
            boolean valid,
            String resetReason) {}

    public static RecipeStreamEvent liveChanged(
            String siteId, String lineId, UUID recipeId, UUID recipeVersionId, boolean live, String notLiveReason) {
        return new RecipeStreamEvent(
                EventType.LIVE_CHANGED,
                siteId,
                lineId,
                recipeId,
                recipeVersionId,
                live,
                notLiveReason,
                null,
                null,
                Instant.now(),
                null,
                null,
                null);
    }

    public static RecipeStreamEvent execution(
            String siteId,
            String lineId,
            UUID recipeId,
            UUID recipeVersionId,
            String outcome,
            UUID commandId) {
        return new RecipeStreamEvent(
                EventType.EXECUTION,
                siteId,
                lineId,
                recipeId,
                recipeVersionId,
                null,
                null,
                outcome,
                commandId,
                Instant.now(),
                null,
                null,
                null);
    }

    public static RecipeStreamEvent circuitTripped(
            String siteId, String lineId, UUID recipeId, UUID recipeVersionId) {
        return new RecipeStreamEvent(
                EventType.CIRCUIT_TRIPPED,
                siteId,
                lineId,
                recipeId,
                recipeVersionId,
                false,
                "CIRCUIT_TRIPPED",
                "CIRCUIT_TRIPPED",
                null,
                Instant.now(),
                null,
                null,
                null);
    }

    public static RecipeStreamEvent interventionRequired(
            String siteId,
            String lineId,
            UUID recipeId,
            UUID recipeVersionId,
            String recipeCode,
            String detail) {
        return new RecipeStreamEvent(
                EventType.INTERVENTION_REQUIRED,
                siteId,
                lineId,
                recipeId,
                recipeVersionId,
                true,
                null,
                RecipeExecutionOutcomeNames.INTERVENTION_REQUIRED,
                null,
                Instant.now(),
                null,
                recipeCode,
                detail);
    }

    public static RecipeStreamEvent signalUpdate(
            String siteId, String lineId, Instant capturedAt, List<SignalSummary> signals) {
        return new RecipeStreamEvent(
                EventType.SIGNAL_UPDATE,
                siteId,
                lineId,
                null,
                null,
                null,
                null,
                null,
                null,
                capturedAt,
                signals,
                null,
                null);
    }

    /** Wire names without depending on the recipe module domain enum. */
    private static final class RecipeExecutionOutcomeNames {
        static final String INTERVENTION_REQUIRED = "INTERVENTION_REQUIRED";

        private RecipeExecutionOutcomeNames() {}
    }
}

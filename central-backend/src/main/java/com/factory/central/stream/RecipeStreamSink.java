package com.factory.central.stream;

/**
 * Narrow outbound port for {@code RECIPE_EVENT} SSE events. Implemented by {@link TelemetryStreamHub};
 * recipe module depends on this interface, not stream internals.
 */
public interface RecipeStreamSink {

    void publishRecipeEvent(RecipeStreamEvent event);
}

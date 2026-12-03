package com.factory.central.stream;

/**
 * Narrow outbound port for {@code BATCH_EVENT} SSE events. Implemented by {@link TelemetryStreamHub};
 * recipe module depends on this interface, not stream internals.
 */
public interface BatchStreamSink {

    void publishBatchEvent(BatchStreamEvent event);
}
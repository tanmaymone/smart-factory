package com.factory.edge.opcua;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.factory.edge.buffer.StoreAndForwardQueue;
import com.factory.edge.filter.DeadbandFilter;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("EDGE-CMD-READBACK")
class CommandReadbackFanoutTest {

    private static final Instant T1 = Instant.parse("2026-12-08T10:40:14Z");
    private static final Instant T2 = Instant.parse("2026-12-08T10:58:42Z");

    @Test
    void commandReadbackUpdatesObservationAndQueuesTelemetryWhenOverDeadband() {
        OpcUaProperties.TagConfig tag = feedSetpointTag();
        TagObservationStore store = new TagObservationStore();
        OpcUaDiagnosticsSink diagnostics = new OpcUaDiagnosticsSink(new OpcUaLinkHealth(), store);
        StoreAndForwardQueue queue = mock(StoreAndForwardQueue.class);
        ReadingPipeline pipeline = new ReadingPipeline(diagnostics, queue);
        pipeline.replaceFilter(new DeadbandFilter(List.of(tag)));

        pipeline.accept(TagReading.fromCommandReadback(tag, 900.0, T1, true));
        pipeline.accept(TagReading.fromCommandReadback(tag, 1900.0, T2, true));

        TagObservationStore.Observation obs = store.get("HOWRAH", "MX_01", "GYP_FEED_SP_KGH");
        assertThat(obs).isNotNull();
        assertThat(obs.value()).isEqualTo(1900.0);
        assertThat(obs.observedAt()).isNotNull();
        assertThat(obs.emitted()).isTrue();

        verify(queue, org.mockito.Mockito.times(2))
                .offer(org.mockito.ArgumentMatchers.any());
    }

    private static OpcUaProperties.TagConfig feedSetpointTag() {
        OpcUaProperties.TagConfig tag = new OpcUaProperties.TagConfig();
        tag.setSiteId("HOWRAH");
        tag.setLineId("MX_01");
        tag.setTagCode("GYP_FEED_SP_KGH");
        tag.setNodeId("nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007");
        tag.setDeadband(1.0);
        tag.setWritable(true);
        return tag;
    }
}
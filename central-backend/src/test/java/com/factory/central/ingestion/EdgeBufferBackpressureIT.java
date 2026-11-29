package com.factory.central.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.InMemoryEdgeHealthCache;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TelemetryStreamSink;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("EDGE-M45-02")
class EdgeBufferBackpressureIT {

    private static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");

    @Test
    void heartbeatPayloadStoresBufferBackpressureFields() throws Exception {
        EdgeHealthCache cache = new InMemoryEdgeHealthCache();
        CapturingSink sink = new CapturingSink();
        StalenessProperties props = new StalenessProperties();
        props.setEdgeHeartbeatStaleMs(30_000);
        EdgeHealthMetrics metrics = new EdgeHealthMetrics(new io.micrometer.core.instrument.simple.SimpleMeterRegistry(), cache, props, Clock.fixed(T0, ZoneOffset.UTC));
        EdgeHeartbeatMqttHandler handler =
                new EdgeHeartbeatMqttHandler(cache, sink, props, metrics, new ObjectMapper().findAndRegisterModules(), Clock.fixed(T0, ZoneOffset.UTC));

        String json =
                """
                {
                  "siteId": "INDORE",
                  "timestamp": "2026-11-29T10:00:00Z",
                  "plcConnected": true,
                  "phase": "UP",
                  "appliedVersion": 4,
                  "activeProtocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost",
                  "bufferedMessagesCount": 5,
                  "bufferMaxCapacity": 5,
                  "bufferUtilizationPercent": 100.0,
                  "bufferDroppedCount": 3,
                  "bufferLastDroppedAt": "2026-11-29T10:00:00Z"
                }
                """;
        handler.handle("site/INDORE/edge/status", new MqttMessage(json.getBytes(StandardCharsets.UTF_8)));

        EdgeHealthState stored = cache.get("INDORE").orElseThrow();
        assertThat(stored.bufferMaxCapacity()).isEqualTo(5);
        assertThat(stored.bufferUtilizationPercent()).isEqualTo(100.0);
        assertThat(stored.bufferDroppedCount()).isEqualTo(3);
        assertThat(stored.bufferLastDroppedAt()).isEqualTo(T0);
        assertThat(sink.view.bufferDroppedCount()).isEqualTo(3);
    }

    private static final class CapturingSink implements TelemetryStreamSink {
        EdgeHealthView view;

        @Override
        public void publishTag(com.factory.central.cache.LatestTagState state) {}

        @Override
        public void publishAlarm(com.factory.central.cache.LatestTagState state) {}

        @Override
        public void publishEdgeStatus(EdgeHealthView edge) {
            this.view = edge;
        }
    }
}
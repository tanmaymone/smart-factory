package com.factory.edge.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.factory.edge.buffer.BufferStats;
import com.factory.edge.buffer.StoreAndForwardQueue;
import com.factory.edge.config.EdgeApplyState;
import com.factory.edge.config.EdgeApplyView;
import com.factory.edge.config.EdgeConfigProperties;
import com.factory.edge.opcua.OpcUaLinkHealth;
import com.factory.edge.opcua.OpcUaProperties;
import com.factory.edge.opcua.OpcUaSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@Tag("EDGE-M44")
@ExtendWith(MockitoExtension.class)
class EdgeHeartbeatPublisherTest {

    @Mock
    private OpcUaSession session;

    @Mock
    private StoreAndForwardQueue queue;

    @Mock
    private MqttTelemetryLink telemetryLink;

    @Test
    void publishOnceIdlePayload() throws Exception {
        EdgeConfigProperties edgeConfig = new EdgeConfigProperties();
        edgeConfig.setConfigSyncEnabled(true);
        edgeConfig.setSiteId("INDORE");
        OpcUaProperties opcUa = new OpcUaProperties();
        opcUa.setEndpointUrl("opc.tcp://localhost:53530/OPCUA/SimulationServer");
        OpcUaLinkHealth linkHealth = new OpcUaLinkHealth();
        linkHealth.markIdle();
        EdgeApplyState applyState = new EdgeApplyState();
        applyState.set(new EdgeApplyView(5L, "hash", Instant.parse("2026-11-29T00:00:00Z"), java.util.List.of(), 0, 0));
        when(queue.stats()).thenReturn(BufferStats.of(0, 10_000, 0L, null));
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T07:31:00.000Z"), ZoneOffset.UTC);
        EdgeHeartbeatPublisher publisher =
                new EdgeHeartbeatPublisher(
                        edgeConfig,
                        opcUa,
                        linkHealth,
                        session,
                        applyState,
                        queue,
                        telemetryLink,
                        new ObjectMapper().findAndRegisterModules(),
                        clock);
        publisher.publishOnce();
        ArgumentCaptor<String> topic = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(telemetryLink).publishStatus(topic.capture(), json.capture());
        assertThat(topic.getValue()).isEqualTo("site/INDORE/edge/status");
        EdgeHeartbeatPayload parsed =
                new ObjectMapper().findAndRegisterModules().readValue(json.getValue(), EdgeHeartbeatPayload.class);
        assertThat(parsed.phase()).isEqualTo("IDLE");
        assertThat(parsed.plcConnected()).isFalse();
        assertThat(parsed.appliedVersion()).isEqualTo(5L);
        assertThat(parsed.siteId()).isEqualTo("INDORE");
        assertThat(json.getValue()).doesNotContain("password").doesNotContain("pki");
    }
}
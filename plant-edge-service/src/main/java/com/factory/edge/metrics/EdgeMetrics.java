package com.factory.edge.metrics;

import com.factory.edge.buffer.StoreAndForwardQueue;
import com.factory.edge.command.MqttCommandLink;
import com.factory.edge.config.EdgeConfigProperties;
import com.factory.edge.mqtt.MqttTelemetryLink;
import com.factory.edge.opcua.OpcUaLinkHealth;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class EdgeMetrics {

    public EdgeMetrics(
            MeterRegistry registry,
            EdgeConfigProperties edgeConfig,
            StoreAndForwardQueue queue,
            MqttTelemetryLink telemetryLink,
            MqttCommandLink commandLink,
            OpcUaLinkHealth opcUaLinkHealth) {
        String site = edgeConfig.getNormalizedSiteId();

        Gauge.builder("edge.buffer.depth", queue, q -> q.stats().bufferedCount())
                .description("SQLite telemetry buffer depth")
                .tag("site", site)
                .register(registry);
        Gauge.builder("edge.buffer.capacity", queue, q -> (double) q.stats().maxCapacity())
                .description("SQLite telemetry buffer max capacity")
                .tag("site", site)
                .register(registry);
        Gauge.builder(
                        "edge.buffer.utilization.ratio",
                        queue,
                        q -> q.stats().utilizationPercent() / 100.0)
                .description("SQLite buffer utilization ratio (0..1)")
                .tag("site", site)
                .register(registry);
        Gauge.builder("edge.buffer.dropped", queue, q -> (double) q.stats().droppedCount())
                .description("Cumulative telemetry rows dropped by buffer overflow")
                .tag("site", site)
                .register(registry);

        Gauge.builder(
                        "edge.mqtt.telemetry.connected",
                        telemetryLink,
                        l -> l.isAvailable() ? 1.0 : 0.0)
                .description("Edge telemetry MQTT client connected")
                .tag("site", site)
                .register(registry);
        Gauge.builder("edge.mqtt.command.connected", commandLink, l -> l.isConnected() ? 1.0 : 0.0)
                .description("Edge command MQTT subscriber connected (ACL suback OK)")
                .tag("site", site)
                .register(registry);

        Gauge.builder(
                        "edge.opcua.connected",
                        opcUaLinkHealth,
                        h -> {
                            var snap = h.snapshot();
                            return "UP".equals(snap.phase()) ? 1.0 : 0.0;
                        })
                .description("OPC UA session phase UP")
                .tag("site", site)
                .register(registry);

        for (String phase : new String[] {"UP", "IDLE", "BACKOFF", "SECURITY_REJECTED", "STARTING", "STOPPED"}) {
            Gauge.builder(
                            "edge.opcua.phase",
                            opcUaLinkHealth,
                            h -> {
                                String current = h.snapshot().phase();
                                return phase.equals(current == null ? "" : current.toUpperCase()) ? 1.0 : 0.0;
                            })
                    .description("OPC UA probe phase indicator")
                    .tag("site", site)
                    .tag("phase", phase)
                    .register(registry);
        }
    }
}
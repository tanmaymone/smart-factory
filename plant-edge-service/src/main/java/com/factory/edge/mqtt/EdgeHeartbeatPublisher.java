package com.factory.edge.mqtt;

import com.factory.edge.buffer.BufferStats;
import com.factory.edge.buffer.StoreAndForwardQueue;
import com.factory.edge.config.EdgeApplyState;
import com.factory.edge.config.EdgeConfigProperties;
import com.factory.edge.opcua.OpcUaLinkHealth;
import com.factory.edge.opcua.OpcUaProperties;
import com.factory.edge.opcua.OpcUaSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Publishes periodic health heartbeats to {@code site/{siteId}/edge/status}. */
@Component
public class EdgeHeartbeatPublisher {

    private static final Logger log = LoggerFactory.getLogger(EdgeHeartbeatPublisher.class);
    private static final String ACTIVE_PROTOCOL = "OPC_UA";

    private final EdgeConfigProperties edgeConfig;
    private final OpcUaProperties opcUaProperties;
    private final OpcUaLinkHealth linkHealth;
    private final OpcUaSession session;
    private final EdgeApplyState applyState;
    private final StoreAndForwardQueue queue;
    private final MqttTelemetryLink telemetryLink;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "edge-heartbeat");
                t.setDaemon(true);
                return t;
            });

    public EdgeHeartbeatPublisher(
            EdgeConfigProperties edgeConfig,
            OpcUaProperties opcUaProperties,
            OpcUaLinkHealth linkHealth,
            OpcUaSession session,
            EdgeApplyState applyState,
            StoreAndForwardQueue queue,
            MqttTelemetryLink telemetryLink,
            ObjectMapper objectMapper,
            Clock clock) {
        this.edgeConfig = edgeConfig;
        this.opcUaProperties = opcUaProperties;
        this.linkHealth = linkHealth;
        this.session = session;
        this.applyState = applyState;
        this.queue = queue;
        this.telemetryLink = telemetryLink;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        telemetryLink.bindHeartbeatOnConnect(() -> scheduler.execute(this::publishOnce));
        if (!edgeConfig.isHeartbeatEnabled()) {
            return;
        }
        long interval = Math.max(1_000L, edgeConfig.getHeartbeatIntervalMs());
        scheduler.scheduleWithFixedDelay(this::publishOnce, interval, interval, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }

  /** Package-visible for deterministic tests. */
    void publishOnce() {
        if (!edgeConfig.isHeartbeatEnabled()) {
            return;
        }
        String siteId = edgeConfig.getNormalizedSiteId();
        if (siteId.isBlank()) {
            return;
        }
        OpcUaLinkHealth.Snapshot opc = linkHealth.snapshot();
        boolean plcConnected = "UP".equals(opc.phase()) && session.isAvailable();
        Long appliedVersion = applyState.get().appliedVersion();
        BufferStats buffer = queue.stats();
        EdgeHeartbeatPayload payload =
                new EdgeHeartbeatPayload(
                        siteId,
                        clock.instant(),
                        plcConnected,
                        opc.phase(),
                        appliedVersion,
                        ACTIVE_PROTOCOL,
                        opcUaProperties.getEndpointUrl(),
                        buffer.bufferedCount(),
                        buffer.maxCapacity(),
                        buffer.utilizationPercent(),
                        buffer.droppedCount(),
                        buffer.lastDroppedAt());
        try {
            String json = objectMapper.writeValueAsString(payload);
            telemetryLink.publishStatus("site/" + siteId + "/edge/status", json);
        } catch (Exception ex) {
            log.debug("EDGE heartbeat publish skipped: {}", ex.getMessage());
        }
    }
}
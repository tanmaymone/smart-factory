package com.factory.central.ingestion;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthListener;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TelemetryStreamSink;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import com.factory.central.mqtt.MqttInboundHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EdgeHeartbeatMqttHandler implements MqttInboundHandler {

    private static final Logger log = LoggerFactory.getLogger(EdgeHeartbeatMqttHandler.class);
    private static final String TOPIC_FILTER = "site/+/edge/status";
    private static final Pattern TOPIC_PATTERN = Pattern.compile("^site/([^/]+)/edge/status$");

    private final EdgeHealthCache edgeHealthCache;
    private final TelemetryStreamSink streamSink;
    private final StalenessProperties stalenessProperties;
    private final EdgeHealthMetrics edgeHealthMetrics;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final List<EdgeHealthListener> edgeHealthListeners;

    public EdgeHeartbeatMqttHandler(
            EdgeHealthCache edgeHealthCache,
            TelemetryStreamSink streamSink,
            StalenessProperties stalenessProperties,
            EdgeHealthMetrics edgeHealthMetrics,
            ObjectMapper objectMapper,
            Clock clock) {
        this(edgeHealthCache, streamSink, stalenessProperties, edgeHealthMetrics, objectMapper, clock, List.of());
    }

    @Autowired
    public EdgeHeartbeatMqttHandler(
            EdgeHealthCache edgeHealthCache,
            TelemetryStreamSink streamSink,
            StalenessProperties stalenessProperties,
            EdgeHealthMetrics edgeHealthMetrics,
            ObjectMapper objectMapper,
            Clock clock,
            List<EdgeHealthListener> edgeHealthListeners) {
        this.edgeHealthCache = edgeHealthCache;
        this.streamSink = streamSink;
        this.stalenessProperties = stalenessProperties;
        this.edgeHealthMetrics = edgeHealthMetrics;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.edgeHealthListeners = edgeHealthListeners == null ? List.of() : List.copyOf(edgeHealthListeners);
    }

    @Override
    public String topicFilter() {
        return TOPIC_FILTER;
    }

    @Override
    public void handle(String topic, MqttMessage message) {
        Matcher matcher = TOPIC_PATTERN.matcher(topic);
        if (!matcher.matches()) {
            return;
        }
        String topicSiteId = matcher.group(1);
        try {
            JsonNode body = objectMapper.readTree(new String(message.getPayload(), StandardCharsets.UTF_8));
            String payloadSiteId = text(body, "siteId");
            if (payloadSiteId == null || !topicSiteId.equals(payloadSiteId)) {
                log.warn("Ignoring heartbeat site mismatch topic={} payloadSite={}", topic, payloadSiteId);
                return;
            }
            String phase = text(body, "phase");
            if (phase == null || phase.isBlank()) {
                log.warn("Ignoring heartbeat with missing phase site={}", topicSiteId);
                return;
            }
            Instant edgeTimestamp = parseInstant(body.get("timestamp"));
            Instant receivedAt = clock.instant();
            EdgeHealthState state =
                    new EdgeHealthState(
                            payloadSiteId,
                            edgeTimestamp,
                            receivedAt,
                            body.path("plcConnected").asBoolean(false),
                            phase,
                            body.hasNonNull("appliedVersion") ? body.get("appliedVersion").asLong() : null,
                            text(body, "activeProtocol"),
                            text(body, "endpointUrl"),
                            body.path("bufferedMessagesCount").asInt(0),
                            body.has("bufferMaxCapacity") && !body.get("bufferMaxCapacity").isNull()
                                    ? body.get("bufferMaxCapacity").asInt()
                                    : null,
                            body.has("bufferUtilizationPercent") && !body.get("bufferUtilizationPercent").isNull()
                                    ? body.get("bufferUtilizationPercent").asDouble()
                                    : null,
                            body.path("bufferDroppedCount").asLong(0),
                            parseInstant(body.get("bufferLastDroppedAt")));
            edgeHealthMetrics.registerSite(payloadSiteId);
            edgeHealthCache.put(state);
            EdgeHealthView view = EdgeHealthEvaluator.evaluateSite(state, receivedAt, stalenessProperties);
            streamSink.publishEdgeStatus(view);
            notifyEdgeHealthListeners(view);
        } catch (Exception ex) {
            log.warn("Failed to process edge heartbeat topic={}: {}", topic, ex.getMessage());
        }
    }

    private void notifyEdgeHealthListeners(EdgeHealthView view) {
        for (EdgeHealthListener listener : edgeHealthListeners) {
            try {
                listener.onEdgeHealthUpdated(view);
            } catch (Exception ex) {
                log.warn(
                        "EdgeHealthListener failed site={}: {}",
                        view.siteId(),
                        ex.getMessage());
            }
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value.isBlank() ? null : value;
    }

    private static Instant parseInstant(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return Instant.parse(node.asText());
        } catch (Exception e) {
            return null;
        }
    }
}
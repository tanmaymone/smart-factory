package com.factory.central.ingestion;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Tag("SF-M1.4")
class TelemetryIngestIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @Container
    static GenericContainer<?> mosquitto = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto-test.conf"),
                    "/mosquitto/config/mosquitto.conf");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.mqtt.client-id", () -> "central-backend-it-" + UUID.randomUUID());
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    private Cookie adminCookie;

    @org.junit.jupiter.api.BeforeEach
    void loginAdmin() throws Exception {
        adminCookie = AuthTestSupport.adminSession(mockMvc);
    }

    @Test
    @Order(1)
    void httpIngestUpdatesHistoryAlarmsAndSupportsPartialFailures() throws Exception {
        Instant criticalTs = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String criticalIso = criticalTs.toString();
        String critical =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "%s",
                  "readings": [
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 85.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "%s"
                    }
                  ]
                }
                """
                        .formatted(criticalIso, criticalIso);
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(critical))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1));

        mockMvc.perform(get("/api/telemetry/alarms")
                        .cookie(adminCookie)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tagCode").value("REACTOR_TEMP_C"))
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[0].alarmFrozen").value(false));

        mockMvc.perform(
                        get("/api/telemetry/history")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "REACTOR_TEMP_C")
                                .param("from", criticalTs.minusSeconds(1).toString())
                                .param("to", criticalTs.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(
                        get("/api/telemetry/history")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "REACTOR_TEMP_C")
                                .param("from", criticalTs.toString())
                                .param("to", criticalTs.plusSeconds(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].numericValue").value(85.0))
                .andExpect(jsonPath("$[0].time").value(criticalIso));

        String spreadTagCreate =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "STATS_SPREAD_TAG",
                  "description": "Stats spread IT",
                  "protocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                  "externalAddress": "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=9001",
                  "dataType": "FLOAT",
                  "unit": "",
                  "writable": false,
                  "deadband": 0,
                  "lifecycle": "ACTIVE"
                }
                """;
        mockMvc.perform(post("/api/registry/tags")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spreadTagCreate))
                .andExpect(status().isCreated());

        String spreadBatch =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-11-20T10:01:00Z",
                  "readings": [
                    {
                      "tagCode": "STATS_SPREAD_TAG",
                      "value": 10.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-11-20T10:00:00Z"
                    },
                    {
                      "tagCode": "STATS_SPREAD_TAG",
                      "value": 20.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-11-20T10:00:30Z"
                    },
                    {
                      "tagCode": "STATS_SPREAD_TAG",
                      "value": 30.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-11-20T10:01:00Z"
                    }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spreadBatch))
                .andExpect(status().isAccepted());

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "STATS_SPREAD_TAG")
                                .param("from", "2026-11-20T10:00:00Z")
                                .param("to", "2026-11-20T10:02:00Z")
                                .param("interval", "1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCount").value(3))
                .andExpect(jsonPath("$.max").value(30.0))
                .andExpect(jsonPath("$.avg").value(20.0))
                .andExpect(jsonPath("$.stdDev").value(10.0))
                .andExpect(jsonPath("$.buckets.length()").value(2));

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "STATS_SPREAD_TAG")
                                .param("from", "2026-11-20T10:00:00Z")
                                .param("to", "2026-11-20T10:02:00Z")
                                .param("interval", "30s"))
                .andExpect(status().isBadRequest());

        Instant clearTs = criticalTs.plusSeconds(10);
        String clearIso = clearTs.toString();
        String cleared =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "%s",
                  "readings": [
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 50.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "%s"
                    }
                  ]
                }
                """
                        .formatted(clearIso, clearIso);
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(cleared))
                .andExpect(status().isAccepted());

        mockMvc.perform(get("/api/telemetry/alarms")
                        .cookie(adminCookie)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        Instant badTs = clearTs.plusSeconds(10);
        String badIso = badTs.toString();
        String bad =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "%s",
                  "readings": [
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 85.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "%s"
                    }
                  ]
                }
                """
                        .formatted(badIso, badIso);
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isAccepted());
        Instant freezeTs = badTs.plusSeconds(10);
        String freezeIso = freezeTs.toString();
        String freeze =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "%s",
                  "readings": [
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 40.0,
                      "quality": "BAD",
                      "sourceTimestamp": "%s"
                    }
                  ]
                }
                """
                        .formatted(freezeIso, freezeIso);
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(freeze))
                .andExpect(status().isAccepted());

        mockMvc.perform(get("/api/telemetry/alarms")
                        .cookie(adminCookie)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[0].alarmFrozen").value(true))
                .andExpect(jsonPath("$[0].quality").value("BAD"));

        String partial =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-11-19T12:04:00Z",
                  "readings": [
                    { "tagCode": "VALVE_101_POS", "value": 10.0, "quality": "GOOD" },
                    { "tagCode": "MISSING_TAG", "value": 1.0, "quality": "GOOD" }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(partial))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.errors[0].index").value(1))
                .andExpect(jsonPath("$.errors[0].code").value("TAG_NOT_FOUND"));

        String allInvalid =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-11-19T12:05:00Z",
                  "readings": [
                    { "tagCode": "VALVE_101_POS", "value": "nope", "quality": "GOOD" },
                    { "tagCode": "REACTOR_TEMP_C", "value": "nope", "quality": "GOOD" }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(allInvalid))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.errors.length()").value(2));

        String mixed =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-11-19T12:06:00Z",
                  "readings": [
                    { "tagCode": "MISSING_A", "value": 1.0, "quality": "GOOD" },
                    { "tagCode": "VALVE_101_POS", "value": "nope", "quality": "GOOD" }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON).content(mixed))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INGEST_REJECTED"));
    }

    @Test
    @Order(2)
    void mqttIngestUpdatesLatestState() throws Exception {
        Instant mqttTs = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String mqttIso = mqttTs.toString();
        String payload =
                """
                {
                  "messageId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "%s",
                  "readings": [
                    {
                      "tagCode": "VALVE_101_POS",
                      "value": 75.5,
                      "dataType": "FLOAT",
                      "quality": "GOOD",
                      "sourceTimestamp": "%s"
                    }
                  ]
                }
                """
                        .formatted(mqttIso, mqttIso);

        String broker = "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883);
        try (MqttClient client = new MqttClient(broker, "telemetry-it-publisher-" + UUID.randomUUID())) {
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(false);
            options.setCleanSession(true);
            client.connect(options);
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(1);
            client.publish("site/INDORE/line/LINE-01/telemetry", message);
            client.disconnect();
        }

        await().atMost(Duration.ofSeconds(20))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> mockMvc.perform(
                                get("/api/telemetry/latest")
                                        .cookie(adminCookie)
                                        .param("siteId", "INDORE")
                                        .param("lineId", "LINE-01")
                                        .param("tagCode", "VALVE_101_POS"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].value").value(75.5))
                        .andExpect(jsonPath("$[0].quality").value("GOOD")));
    }

    @Test
    @Order(3)
    @Tag("SF-M45")
    void historyStatsExtremaQualityAndBucketCap() throws Exception {
        String extremaBatch =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-12-20T10:01:10Z",
                  "readings": [
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 10.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-12-20T10:00:00Z"
                    },
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 30.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-12-20T10:00:10Z"
                    },
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 20.0,
                      "quality": "BAD",
                      "sourceTimestamp": "2026-12-20T10:00:20Z"
                    },
                    {
                      "tagCode": "REACTOR_TEMP_C",
                      "value": 40.0,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-12-20T10:01:10Z"
                    }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(extremaBatch))
                .andExpect(status().isAccepted());

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "REACTOR_TEMP_C")
                                .param("from", "2026-12-20T10:00:00Z")
                                .param("to", "2026-12-20T10:02:00Z")
                                .param("interval", "1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCount").value(4))
                .andExpect(jsonPath("$.min").value(10.0))
                .andExpect(jsonPath("$.minAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$.max").value(40.0))
                .andExpect(jsonPath("$.maxAt").value("2026-12-20T10:01:10Z"))
                .andExpect(jsonPath("$.avg").value(25.0))
                .andExpect(jsonPath("$.badQualityCount").value(1))
                .andExpect(jsonPath("$.max").exists())
                .andExpect(jsonPath("$.avg").exists())
                .andExpect(jsonPath("$.stdDev").exists())
                .andExpect(jsonPath("$.buckets.length()").value(2))
                .andExpect(jsonPath("$.buckets[0].min").value(10.0))
                .andExpect(jsonPath("$.buckets[0].max").value(30.0))
                .andExpect(jsonPath("$.buckets[0].avg").value(20.0))
                .andExpect(jsonPath("$.buckets[0].sampleCount").value(3))
                .andExpect(jsonPath("$.buckets[0].badQualityCount").value(1))
                .andExpect(jsonPath("$.buckets[1].min").value(40.0))
                .andExpect(jsonPath("$.buckets[1].max").value(40.0))
                .andExpect(jsonPath("$.buckets[1].avg").value(40.0))
                .andExpect(jsonPath("$.buckets[1].sampleCount").value(1))
                .andExpect(jsonPath("$.buckets[1].badQualityCount").value(0));

        mockMvc.perform(
                        get("/api/telemetry/history")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "REACTOR_TEMP_C")
                                .param("from", "2026-12-20T10:00:20Z")
                                .param("to", "2026-12-20T10:00:21Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].quality").value("BAD"))
                .andExpect(jsonPath("$[0].numericValue").value(20.0));

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "REACTOR_TEMP_C")
                                .param("from", "2026-12-20T10:00:00Z")
                                .param("to", "2026-12-21T02:41:00Z")
                                .param("interval", "1m"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("interval"));

        String boolTagCreate =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "STATS_BOOL_GOOD",
                  "description": "BOOL stats IT",
                  "protocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                  "externalAddress": "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=9002",
                  "dataType": "BOOLEAN",
                  "unit": "",
                  "writable": false,
                  "deadband": 0,
                  "lifecycle": "ACTIVE"
                }
                """;
        mockMvc.perform(post("/api/registry/tags")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(boolTagCreate))
                .andExpect(status().isCreated());

        String boolGood =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-12-20T11:00:00Z",
                  "readings": [
                    {
                      "tagCode": "STATS_BOOL_GOOD",
                      "value": true,
                      "quality": "GOOD",
                      "sourceTimestamp": "2026-12-20T11:00:00Z"
                    }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(boolGood))
                .andExpect(status().isAccepted());

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "STATS_BOOL_GOOD")
                                .param("from", "2026-12-20T11:00:00Z")
                                .param("to", "2026-12-20T11:01:00Z")
                                .param("interval", "1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCount").value(0))
                .andExpect(jsonPath("$.badQualityCount").value(0))
                .andExpect(jsonPath("$.buckets").isEmpty());

        String boolBadTagCreate =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "STATS_BOOL_BAD",
                  "description": "BOOL stats IT bad",
                  "protocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                  "externalAddress": "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=9003",
                  "dataType": "BOOLEAN",
                  "unit": "",
                  "writable": false,
                  "deadband": 0,
                  "lifecycle": "ACTIVE"
                }
                """;
        mockMvc.perform(post("/api/registry/tags")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(boolBadTagCreate))
                .andExpect(status().isCreated());

        String boolBad =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "timestamp": "2026-12-20T11:01:00Z",
                  "readings": [
                    {
                      "tagCode": "STATS_BOOL_BAD",
                      "value": false,
                      "quality": "BAD",
                      "sourceTimestamp": "2026-12-20T11:01:00Z"
                    }
                  ]
                }
                """;
        mockMvc.perform(post("/api/telemetry/ingest")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(boolBad))
                .andExpect(status().isAccepted());

        mockMvc.perform(
                        get("/api/telemetry/history/stats")
                                .cookie(adminCookie)
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "STATS_BOOL_BAD")
                                .param("from", "2026-12-20T11:01:00Z")
                                .param("to", "2026-12-20T11:02:00Z")
                                .param("interval", "1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleCount").value(0))
                .andExpect(jsonPath("$.badQualityCount").value(0))
                .andExpect(jsonPath("$.buckets").isEmpty());
    }
}

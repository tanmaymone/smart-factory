package com.factory.central.registry;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.command.CommandAuditJdbcRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.factory.central.CentralBackendApplication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(classes = CentralBackendApplication.class)
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-CRIT-01")
class CriticalTagRegistryIT {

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
        AuthTestSupport.registerBootstrapAdmin(registry);
        AuthTestSupport.registerBootstrapEdgeTokens(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CommandAuditJdbcRepository auditLogRepository;

    @Autowired
    private TagMappingRepository tagMappingRepository;

    private Cookie adminCookie;
    private Cookie operatorCookie;

    @Autowired
    private com.factory.central.access.ActorRepository actorRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @BeforeEach
    void seedOperator() throws Exception {
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "operator@factory.com",
                "Operator",
                com.factory.central.access.ActorRole.OPERATOR,
                "op-pass-1234");
        adminCookie = AuthTestSupport.adminSession(mockMvc);
        operatorCookie = AuthTestSupport.login(mockMvc, "operator@factory.com", "op-pass-1234");
    }

    @Test
    void registryCriticalFlagBatchAndEdgeManifest() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/registry/tags")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId": "INDORE",
                                  "lineId": "LINE-01",
                                  "tagCode": "CRIT_IT_A",
                                  "description": "critical it",
                                  "protocol": "OPC_UA",
                                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                                  "externalAddress": "ns=3;s=Temp",
                                  "dataType": "FLOAT",
                                  "unit": "%",
                                  "writable": true,
                                  "minValue": 0,
                                  "maxValue": 100,
                                  "deadband": 0.1,
                                  "warningLow": null,
                                  "warningHigh": null,
                                  "criticalLow": null,
                                  "criticalHigh": null,
                                  "interlockRuleKey": null,
                                  "lifecycle": "ACTIVE"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.critical").value(false))
                .andReturn();

        String tagId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("id")
                .asText();

        mockMvc.perform(put("/api/registry/tags/" + tagId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId": "INDORE",
                                  "lineId": "LINE-01",
                                  "tagCode": "CRIT_IT_A",
                                  "description": "critical it",
                                  "protocol": "OPC_UA",
                                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                                  "externalAddress": "ns=3;s=Temp",
                                  "dataType": "FLOAT",
                                  "unit": "%",
                                  "writable": true,
                                  "minValue": 0,
                                  "maxValue": 100,
                                  "deadband": 0.1,
                                  "critical": true,
                                  "lifecycle": "ACTIVE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.critical").value(true));

        mockMvc.perform(put("/api/registry/tags/" + tagId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId": "INDORE",
                                  "lineId": "LINE-01",
                                  "tagCode": "CRIT_IT_A",
                                  "description": "still critical",
                                  "protocol": "OPC_UA",
                                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                                  "externalAddress": "ns=3;s=Temp",
                                  "dataType": "FLOAT",
                                  "unit": "%",
                                  "writable": true,
                                  "minValue": 0,
                                  "maxValue": 100,
                                  "deadband": 0.1,
                                  "lifecycle": "ACTIVE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.critical").value(true));

        MvcResult beforeEdge = mockMvc.perform(get("/api/edge/INDORE/config")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestSupport.INDORE_EDGE_TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode beforeConfig =
                objectMapper.readTree(beforeEdge.getResponse().getContentAsString());
        long versionBefore = beforeConfig.get("version").asLong();
        String hashBefore = beforeConfig.get("contentHash").asText();

        mockMvc.perform(put("/api/registry/tags/" + tagId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId": "INDORE",
                                  "lineId": "LINE-01",
                                  "tagCode": "CRIT_IT_A",
                                  "description": "still critical",
                                  "protocol": "OPC_UA",
                                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                                  "externalAddress": "ns=3;s=Temp",
                                  "dataType": "FLOAT",
                                  "unit": "%",
                                  "writable": true,
                                  "minValue": 0,
                                  "maxValue": 100,
                                  "deadband": 0.1,
                                  "critical": false,
                                  "lifecycle": "ACTIVE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.critical").value(false));

        MvcResult afterCritical = mockMvc.perform(get("/api/edge/INDORE/config")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestSupport.INDORE_EDGE_TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode after =
                objectMapper.readTree(afterCritical.getResponse().getContentAsString());
        assertThat(after.get("version").asLong()).isEqualTo(versionBefore);
        assertThat(after.get("contentHash").asText()).isEqualTo(hashBefore);
        assertThat(after.at("/tags/CRIT_IT_A/critical").isMissingNode()).isTrue();

        mockMvc.perform(put("/api/registry/tags/" + tagId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId": "INDORE",
                                  "lineId": "LINE-01",
                                  "tagCode": "CRIT_IT_A",
                                  "description": "edge bump",
                                  "protocol": "OPC_UA",
                                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                                  "externalAddress": "ns=3;s=TempBump",
                                  "dataType": "FLOAT",
                                  "unit": "%",
                                  "writable": true,
                                  "minValue": 0,
                                  "maxValue": 100,
                                  "deadband": 0.1,
                                  "lifecycle": "ACTIVE"
                                }
                                """))
                .andExpect(status().isOk());

        MvcResult afterBump = mockMvc.perform(get("/api/edge/INDORE/config")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AuthTestSupport.INDORE_EDGE_TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper
                        .readTree(afterBump.getResponse().getContentAsString())
                        .get("version")
                        .asLong())
                .isGreaterThan(versionBefore);
    }

    @Test
    void nonCriticalWriteStillDispatchesWithoutApprovalRow() throws Exception {
        tagMappingRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow();
        long approvalBefore =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM critical_write_request", Long.class);
        CopyOnWriteArrayList<String> published = new CopyOnWriteArrayList<>();
        MqttClient client = mqttClient("crit-reg-" + UUID.randomUUID());
        try {
            client.subscribe(
                    "site/INDORE/line/LINE-01/commands",
                    1,
                    (IMqttMessageListener) (topic, message) ->
                            published.add(new String(message.getPayload(), StandardCharsets.UTF_8)));

            mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {
                                      "siteId": "INDORE",
                                      "lineId": "LINE-01",
                                      "tagCode": "VALVE_101_POS",
                                      "targetValue": 44.0,
                                      "reason": "non-critical regression"
                                    }
                                    """))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("VALIDATED_DISPATCHED"))
                    .andExpect(jsonPath("$.commandId").exists());

            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(published).isNotEmpty());
        } finally {
            client.disconnectForcibly();
            client.close(true);
        }
        long approvalAfter =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM critical_write_request", Long.class);
        assertThat(approvalAfter).isEqualTo(approvalBefore);
        assertThat(auditLogRepository.count()).isPositive();
    }

    private MqttClient mqttClient(String id) throws Exception {
        String broker =
                "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883);
        MqttClient client = new MqttClient(broker, id);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(false);
        options.setCleanSession(true);
        client.connect(options);
        return client;
    }
}
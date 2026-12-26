package com.factory.central.command;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.command.InletValveOpenInterlockRule;
import com.factory.central.command.RecipeCommandResult;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(
        classes = CentralBackendApplication.class,
        properties = {"app.scheduling.enabled=false", "app.command.timeout-ms=3600000"})
@AutoConfigureMockMvc
@Testcontainers
class CriticalWriteApprovalIT {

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
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CommandAuditJdbcRepository auditLogRepository;

    @Autowired
    private TagMappingRepository tagMappingRepository;

    @Autowired
    private LatestTagCache latestTagCache;

    @Autowired
    private CommandService commandService;

    @Autowired
    private CriticalWriteService criticalWriteService;

    @Autowired
    private IMqttClient centralMqttClient;

    @Autowired
    private com.factory.central.access.ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Cookie operatorCookie;
    private Cookie supervisorCookie;
    private Cookie supervisor2Cookie;
    private Cookie viewerCookie;
    private Cookie adminCookie;

    @BeforeEach
    void seedActors() throws Exception {
        jdbcTemplate.update("DELETE FROM critical_write_request WHERE site_id = ? AND line_id = ?", "INDORE", "LINE-01");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "operator@factory.com",
                "Operator",
                ActorRole.OPERATOR,
                "op-pass-1234");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "supervisor@factory.com",
                "Supervisor",
                ActorRole.SUPERVISOR,
                "sup-pass-1234");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "supervisor2@factory.com",
                "Supervisor Two",
                ActorRole.SUPERVISOR,
                "sup2-pass-1234");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "viewer@factory.com",
                "Viewer",
                ActorRole.VIEWER,
                "view-pass-1234");
        operatorCookie = AuthTestSupport.login(mockMvc, "operator@factory.com", "op-pass-1234");
        supervisorCookie = AuthTestSupport.login(mockMvc, "supervisor@factory.com", "sup-pass-1234");
        supervisor2Cookie = AuthTestSupport.login(mockMvc, "supervisor2@factory.com", "sup2-pass-1234");
        viewerCookie = AuthTestSupport.login(mockMvc, "viewer@factory.com", "view-pass-1234");
        adminCookie = AuthTestSupport.adminSession(mockMvc);
        seedValveGood();
    }

    @Test
    @Tag("SF-CRIT-02")
    void stagesPendingAndDispatchesAfterDifferentApprover() throws Exception {
        markCritical("VALVE_101_POS", true);
        long auditBefore = auditLogRepository.count();
        CopyOnWriteArrayList<String> published = new CopyOnWriteArrayList<>();
        MqttClient client = mqttClient("crit-appr-" + UUID.randomUUID());
        try {
            client.subscribe(
                    "site/INDORE/line/LINE-01/commands",
                    1,
                    (IMqttMessageListener) (topic, message) ->
                            published.add(new String(message.getPayload(), StandardCharsets.UTF_8)));

            MvcResult staged = mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {
                                      "siteId": "INDORE",
                                      "lineId": "LINE-01",
                                      "tagCode": "VALVE_101_POS",
                                      "targetValue": 48.0,
                                      "requestedBy": "spoof@factory.com",
                                      "reason": "critical write"
                                    }
                                    """))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                    .andExpect(jsonPath("$.approvalRequestId").exists())
                    .andExpect(jsonPath("$.commandId").doesNotExist())
                    .andReturn();

            String approvalId = objectMapper
                    .readTree(staged.getResponse().getContentAsString())
                    .get("approvalRequestId")
                    .asText();
            assertThat(auditLogRepository.count()).isEqualTo(auditBefore);
            await().during(Duration.ofMillis(400)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> assertThat(published).isEmpty());

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(operatorCookie))
                    .andExpect(status().isForbidden());

            MvcResult approveResult = mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(supervisorCookie))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("VALIDATED_DISPATCHED"))
                    .andExpect(jsonPath("$.commandId").exists())
                    .andReturn();

            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(published).hasSize(1));
            assertThat(auditLogRepository.count()).isEqualTo(auditBefore + 1);
            String requestedBy = jdbcTemplate.queryForObject(
                    "SELECT requested_by FROM critical_write_request WHERE id = ?::uuid",
                    String.class,
                    approvalId);
            assertThat(requestedBy).isEqualTo("operator@factory.com");

            String commandId = objectMapper
                    .readTree(approveResult.getResponse().getContentAsString())
                    .get("commandId")
                    .asText();
            publishAck(commandId, "ACKED", 48.0);
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(auditLogRepository
                            .findByCommandId(UUID.fromString(commandId))
                            .orElseThrow()
                            .getStatus())
                    .isEqualTo(CommandStatus.ACKED));
        } finally {
            client.disconnectForcibly();
            client.close(true);
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-02")
    void supervisorCannotSelfReviewCriticalSubmit() throws Exception {
        markCritical("REACTOR_TEMP_SP", true);
        try {
            MvcResult staged = mockMvc.perform(post("/api/commands")
                            .cookie(supervisorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {
                                      "siteId": "INDORE",
                                      "lineId": "LINE-01",
                                      "tagCode": "REACTOR_TEMP_SP",
                                      "targetValue": 40.0,
                                      "reason": "supervisor self-review"
                                    }
                                    """))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                    .andReturn();
            String approvalId = objectMapper
                    .readTree(staged.getResponse().getContentAsString())
                    .get("approvalRequestId")
                    .asText();

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(supervisorCookie))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("APPROVAL_SELF_REVIEW_FORBIDDEN"));

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/reject")
                            .cookie(supervisorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"nope\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("APPROVAL_SELF_REVIEW_FORBIDDEN"));
        } finally {
            markCritical("REACTOR_TEMP_SP", false);
        }
    }

    @Test
    @Tag("SF-CRIT-03")
    void rejectRequiresReasonAndBlocksSecondPending() throws Exception {
        markCritical("VALVE_101_POS", true);
        try {
            MvcResult staged = mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commandBody("VALVE_101_POS", 50.0, "first")))
                    .andExpect(status().isAccepted())
                    .andReturn();
            String approvalId = objectMapper
                    .readTree(staged.getResponse().getContentAsString())
                    .get("approvalRequestId")
                    .asText();

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/reject")
                            .cookie(supervisorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("APPROVAL_REASON_REQUIRED"));

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/reject")
                            .cookie(supervisorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"not safe now\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REJECTED"));

            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(supervisorCookie))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPROVAL_NOT_PENDING"));

            mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commandBody("VALVE_101_POS", 51.0, "after reject")))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

            mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commandBody("VALVE_101_POS", 52.0, "duplicate pending")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPROVAL_ALREADY_PENDING"));
        } finally {
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-02")
    void viewerCannotApproveCriticalWrite() throws Exception {
        markCritical("VALVE_101_POS", true);
        try {
            String approvalId = stagePendingApproval("VALVE_101_POS", 47.0, "viewer gate");
            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(viewerCookie))
                    .andExpect(status().isForbidden());
        } finally {
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-02")
    void lazyExpiryOnApproveTransitionsToExpired() throws Exception {
        markCritical("VALVE_101_POS", true);
        try {
            String approvalId = stagePendingApproval("VALVE_101_POS", 46.0, "lazy expire");
            jdbcTemplate.update(
                    "UPDATE critical_write_request SET expires_at = ? WHERE id = ?::uuid",
                    java.sql.Timestamp.from(Instant.now().minusSeconds(120)),
                    approvalId);
            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                            .cookie(supervisorCookie))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPROVAL_NOT_PENDING"));
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT status FROM critical_write_request WHERE id = ?::uuid", String.class, approvalId))
                    .isEqualTo("EXPIRED");
        } finally {
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-02")
    void sweeperExpiresBackdatedPendingRows() throws Exception {
        markCritical("REACTOR_TEMP_SP", true);
        try {
            String approvalId = stagePendingApproval("REACTOR_TEMP_SP", 41.0, "sweeper");
            jdbcTemplate.update(
                    "UPDATE critical_write_request SET expires_at = ? WHERE id = ?::uuid",
                    java.sql.Timestamp.from(Instant.now().minusSeconds(60)),
                    approvalId);
            criticalWriteService.sweepExpired(Instant.now());
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT status FROM critical_write_request WHERE id = ?::uuid", String.class, approvalId))
                    .isEqualTo("EXPIRED");
        } finally {
            markCritical("REACTOR_TEMP_SP", false);
        }
    }

    @Test
    @Tag("SF-CRIT-02")
    void mqttPublishFailurePreservesApprovedRow() throws Exception {
        markCritical("VALVE_101_POS", true);
        try {
            String approvalId = stagePendingApproval("VALVE_101_POS", 45.0, "mqtt fail");
            centralMqttClient.disconnect();
            try {
                mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                                .cookie(supervisorCookie))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.code").value("MQTT_PUBLISH_FAILED"));
            } finally {
                if (!centralMqttClient.isConnected()) {
                    centralMqttClient.reconnect();
                }
            }
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT status FROM critical_write_request WHERE id = ?::uuid", String.class, approvalId))
                    .isEqualTo("APPROVED");
            UUID commandId = jdbcTemplate.queryForObject(
                    "SELECT command_id FROM critical_write_request WHERE id = ?::uuid", UUID.class, approvalId);
            assertThat(commandId).isNotNull();
            assertThat(auditLogRepository.findByCommandId(commandId).orElseThrow().getStatus())
                    .isEqualTo(CommandStatus.FAILED_EDGE);
        } finally {
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-03")
    void concurrentApproveCasAllowsSingleDispatch() throws Exception {
        markCritical("VALVE_101_POS", true);
        CopyOnWriteArrayList<String> published = new CopyOnWriteArrayList<>();
        MqttClient client = mqttClient("crit-cas-" + UUID.randomUUID());
        try {
            client.subscribe(
                    "site/INDORE/line/LINE-01/commands",
                    1,
                    (IMqttMessageListener) (topic, message) ->
                            published.add(new String(message.getPayload(), StandardCharsets.UTF_8)));
            String approvalId = stagePendingApproval("VALVE_101_POS", 43.0, "concurrent");
            long auditBefore = auditLogRepository.count();
            MockMvc supervisorMvc = AuthTestSupport.secureMvc(webApplicationContext, supervisorCookie);
            MockMvc supervisor2Mvc = AuthTestSupport.secureMvc(webApplicationContext, supervisor2Cookie);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger accepted = new AtomicInteger();
            AtomicInteger conflict = new AtomicInteger();
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    int status = supervisorMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    if (status == 202) {
                        accepted.incrementAndGet();
                    } else if (status == 409) {
                        conflict.incrementAndGet();
                    }
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    int status = supervisor2Mvc.perform(post("/api/commands/approvals/" + approvalId + "/approve"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    if (status == 202) {
                        accepted.incrementAndGet();
                    } else if (status == 409) {
                        conflict.incrementAndGet();
                    }
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
            pool.shutdownNow();
            assertThat(accepted.get()).isEqualTo(1);
            assertThat(conflict.get()).isEqualTo(1);
            assertThat(auditLogRepository.count()).isEqualTo(auditBefore + 1);
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(published).hasSize(1));
        } finally {
            client.disconnectForcibly();
            client.close(true);
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-03")
    void rejectAfterExpiryIsNotPending() throws Exception {
        markCritical("VALVE_101_POS", true);
        try {
            String approvalId = stagePendingApproval("VALVE_101_POS", 42.0, "reject expired");
            jdbcTemplate.update(
                    "UPDATE critical_write_request SET expires_at = ? WHERE id = ?::uuid",
                    java.sql.Timestamp.from(Instant.now().minusSeconds(30)),
                    approvalId);
            mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/reject")
                            .cookie(supervisorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"too late\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPROVAL_NOT_PENDING"));
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT status FROM critical_write_request WHERE id = ?::uuid", String.class, approvalId))
                    .isEqualTo("EXPIRED");
        } finally {
            markCritical("VALVE_101_POS", false);
        }
    }

    @Test
    @Tag("SF-CRIT-04")
    void approvalTimeInterlockRejectsWithoutMqtt() throws Exception {
        JsonNode sp = tagByCode("REACTOR_TEMP_SP");
        mockMvc.perform(put("/api/registry/tags/" + sp.get("id").asText())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registryPutBody(sp, InletValveOpenInterlockRule.KEY, true))))
                .andExpect(status().isOk());

        seedValveGood();
        MvcResult staged = mockMvc.perform(post("/api/commands")
                        .cookie(operatorCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(commandBody("REACTOR_TEMP_SP", 40.0, "with valve open")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();
        String approvalId = objectMapper
                .readTree(staged.getResponse().getContentAsString())
                .get("approvalRequestId")
                .asText();

        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                2.0,
                "GOOD",
                Instant.parse("2026-11-19T12:00:00Z"),
                AlarmSeverity.NONE,
                null));

        long auditBefore = auditLogRepository.count();
        mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                        .cookie(supervisorCookie))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INTERLOCK_REJECTED"))
                ;
        assertThat(auditLogRepository.count()).isEqualTo(auditBefore + 1);

        mockMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve")
                        .cookie(supervisorCookie))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/registry/tags/" + sp.get("id").asText())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registryPutBody(sp, null, false))))
                .andExpect(status().isOk());
    }

    @Test
    @Tag("SF-CRIT-02")
    void recipeAutoBlockedForCriticalTag() {
        UUID tagId = tagMappingRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow()
                .getId();
        jdbcTemplate.update(
                """
                UPDATE command_audit_logs
                   SET status = 'ACKED', applied_value = requested_value, acked_at = now()
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'
                   AND status = 'VALIDATED_DISPATCHED'
                """);
        markCriticalQuiet("VALVE_101_POS", true);
        try {
            RecipeCommandResult result = commandService.executeRecipeCommand(
                    new RecipeCommandRequest(
                            "INDORE",
                            "LINE-01",
                            tagId,
                            "VALVE_101_POS",
                            JsonNodeFactory.instance.numberNode(50),
                            "system:recipe:test:v1",
                            "auto",
                            CommandProvenance.recipeAuto(UUID.randomUUID(), UUID.randomUUID()),
                            Instant.parse("2026-11-19T12:00:00Z")));
            assertThat(result).isInstanceOf(RecipeCommandResult.BlockedCriticalTag.class);
        } finally {
            markCriticalQuiet("VALVE_101_POS", false);
        }
    }

    private String stagePendingApproval(String tagCode, double value, String reason) throws Exception {
        MvcResult staged = mockMvc.perform(post("/api/commands")
                        .cookie(operatorCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(commandBody(tagCode, value, reason)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();
        return objectMapper
                .readTree(staged.getResponse().getContentAsString())
                .get("approvalRequestId")
                .asText();
    }

    private void publishAck(String commandId, String status, Object appliedValue) throws Exception {
        var node = objectMapper.createObjectNode();
        node.put("commandId", commandId);
        node.put("siteId", "INDORE");
        node.put("lineId", "LINE-01");
        node.put("tagCode", "VALVE_101_POS");
        node.put("status", status);
        node.put("appliedValue", String.valueOf(appliedValue));
        node.putNull("errorMessage");
        node.put("executedAt", "2026-11-19T12:05:00.145Z");
        MqttClient client = mqttClient("ack-pub-" + UUID.randomUUID());
        try {
            MqttMessage message = new MqttMessage(objectMapper.writeValueAsBytes(node));
            message.setQos(1);
            client.publish("site/INDORE/line/LINE-01/commands/acks", message);
        } finally {
            client.disconnectForcibly();
            client.close(true);
        }
    }

    private void markCriticalQuiet(String tagCode, boolean critical) {
        try {
            markCritical(tagCode, critical);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void markCritical(String tagCode, boolean critical) throws Exception {
        JsonNode tag = tagByCode(tagCode);
        mockMvc.perform(put("/api/registry/tags/" + tag.get("id").asText())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registryPutBody(tag, tag.path("interlockRuleKey").asText(null), critical))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.critical").value(critical));
    }

    private JsonNode tagByCode(String tagCode) throws Exception {
        JsonNode tags = objectMapper.readTree(mockMvc.perform(get("/api/registry/tags")
                        .cookie(adminCookie)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        for (JsonNode tag : tags) {
            if (tagCode.equals(tag.get("tagCode").asText())) {
                return tag;
            }
        }
        throw new IllegalStateException("missing tag " + tagCode);
    }

    private void seedValveGood() {
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                10.0,
                "GOOD",
                Instant.parse("2026-11-19T12:00:00Z"),
                AlarmSeverity.NONE,
                null));
    }

    private static String commandBody(String tagCode, double value, String reason) {
        return """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "%s",
                  "targetValue": %s,
                  "reason": "%s"
                }
                """
                .formatted(tagCode, value, reason);
    }

    private static java.util.Map<String, Object> registryPutBody(JsonNode sp, String interlockKey, boolean critical) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("siteId", sp.get("siteId").asText());
        body.put("lineId", sp.get("lineId").asText());
        body.put("tagCode", sp.get("tagCode").asText());
        body.put("description", sp.get("description").asText());
        body.put("protocol", sp.get("protocol").asText());
        body.put("endpointUrl", sp.get("endpointUrl").asText());
        body.put("externalAddress", sp.get("externalAddress").asText());
        body.put("dataType", sp.get("dataType").asText());
        body.put("unit", sp.get("unit").asText());
        body.put("writable", sp.get("writable").asBoolean());
        body.put("minValue", sp.get("minValue").asDouble());
        body.put("maxValue", sp.get("maxValue").asDouble());
        body.put("deadband", sp.get("deadband").asDouble());
        body.put("warningLow", sp.get("warningLow").isNull() ? null : sp.get("warningLow").asDouble());
        body.put("warningHigh", sp.get("warningHigh").isNull() ? null : sp.get("warningHigh").asDouble());
        body.put("criticalLow", sp.get("criticalLow").isNull() ? null : sp.get("criticalLow").asDouble());
        body.put("criticalHigh", sp.get("criticalHigh").isNull() ? null : sp.get("criticalHigh").asDouble());
        body.put("interlockRuleKey", interlockKey);
        body.put("critical", critical);
        body.put("lifecycle", sp.path("lifecycle").asText("ACTIVE"));
        return body;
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
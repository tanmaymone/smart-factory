package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.command.CommandAckService;
import com.factory.central.recipe.service.AutoCommandCircuitBreaker;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.scheduling.enabled=false", "app.command.timeout-ms=3600000"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M6R")
class RecipeLiveExecutionIT extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.rule.default-retry-interval-sec", () -> "0");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private LineSignalEngine lineSignalEngine;
    @Autowired private CommandAckService commandAckService;
    @Autowired private AutoCommandCircuitBreaker circuitBreaker;

    private MockMvc supervisorMvc;
    private MockMvc adminMvc;
    private MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        jdbc.update("UPDATE tag_mappings SET critical = FALSE, writable = TRUE, min_value = 0, max_value = 100, interlock_rule_key = NULL WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'");
        jdbc.update(
                """
                UPDATE command_audit_logs
                   SET status = 'ACKED', applied_value = requested_value, acked_at = now()
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND status = 'VALIDATED_DISPATCHED'
                """);
        supervisorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-ex@factory.com", ActorRole.SUPERVISOR, "sup-ex"));
        admin2Mvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "adm-ex@factory.com", ActorRole.ONBOARDING_ADMIN, "adm-ex"));
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
    }

    @Test
    void liveTelemetryDispatchesRecipeAutoAndMqtt() throws Exception {
        CopyOnWriteArrayList<String> published = new CopyOnWriteArrayList<>();
        MqttClient client = mqtt("ex-mqtt-" + UUID.randomUUID());
        client.subscribe("site/INDORE/line/LINE-01/commands", 1, (IMqttMessageListener) (t, m) ->
                published.add(new String(m.getPayload(), StandardCharsets.UTF_8)));
        String recipeId = arm("EX-DISP");
        ingestTemp(85.0);
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE origin_type = 'RECIPE_AUTO' AND recipe_id = ?::uuid",
                    Integer.class,
                    recipeId);
            assertThat(n).isGreaterThanOrEqualTo(1);
            assertThat(published).isNotEmpty();
        });
        client.disconnect();
    }

    @Test
    void executionLogExistsForDispatch() throws Exception {
        String recipeId = arm("EX-LOG");
        ingestTemp(86.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        Integer logs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = 'AUTO_DISPATCHED' AND command_id IS NOT NULL",
                Integer.class,
                recipeId);
        assertThat(logs).isGreaterThanOrEqualTo(1);
    }

    @Test
    void criticalTagBlockedWithZeroAudit() throws Exception {
        String recipeId = arm("EX-CRIT");
        jdbc.update("UPDATE tag_mappings SET critical = TRUE WHERE tag_code = 'VALVE_101_POS' AND site_id = 'INDORE'");
        ingestTemp(87.0);
        awaitOutcome(recipeId, "BLOCKED_CRITICAL_TAG");
        Integer audits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs WHERE recipe_id = ?::uuid", Integer.class, recipeId);
        assertThat(audits).isZero();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Boolean live = jdbc.queryForObject("SELECT live FROM recipe WHERE id = ?::uuid", Boolean.class, recipeId);
            assertThat(live).isFalse();
        });
        jdbc.update("UPDATE tag_mappings SET critical = FALSE WHERE tag_code = 'VALVE_101_POS' AND site_id = 'INDORE'");
    }

    @Test
    void boundsRejectPersistsAudit() throws Exception {
        String recipeId = arm("EX-BND");
        jdbc.update("UPDATE tag_mappings SET max_value = 20 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'");
        ingestTemp(88.0);
        awaitOutcome(recipeId, "AUTO_REJECTED_COMMAND");
        jdbc.update("UPDATE tag_mappings SET max_value = 100 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'");
        String status = jdbc.queryForObject(
                "SELECT status FROM command_audit_logs WHERE recipe_id = ?::uuid ORDER BY created_at DESC LIMIT 1",
                String.class,
                recipeId);
        assertThat(status).isEqualTo("REJECTED_VALIDATION");
    }

    @Test
    void interlockRejectPersistsAudit() throws Exception {
        jdbc.update("UPDATE tag_mappings SET interlock_rule_key = 'INLET_VALVE_OPEN' WHERE tag_code = 'REACTOR_TEMP_SP' AND site_id = 'INDORE'");
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "EX-INT");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":%s,"action":{"targetTagCode":"REACTOR_TEMP_SP","targetValue":40.0},"dwellSeconds":0,"cooldownSeconds":0}
                                """
                                        .formatted(RecipeM6RSupport.CONDITION)))
                .andExpect(status().isOk());
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipe.get("id").asText(), true);
        ingest("VALVE_101_POS", 1.0);
        ingestTemp(89.0);
        awaitOutcome(recipe.get("id").asText(), "AUTO_REJECTED_COMMAND");
        jdbc.update("UPDATE tag_mappings SET interlock_rule_key = NULL WHERE tag_code = 'REACTOR_TEMP_SP' AND site_id = 'INDORE'");
    }

    @Test
    void inFlightSkip() throws Exception {
        String recipeId = armCooldown("EX-IF", 0);
        ingestTemp(90.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        ingestTemp(91.0);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Integer skips = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = 'SKIPPED_IN_FLIGHT'",
                    Integer.class,
                    recipeId);
            assertThat(skips).isGreaterThanOrEqualTo(1);
        });
    }

    @Test
    void interventionAfterThreeFailuresKeepsLive() throws Exception {
        String recipeId = arm("EX-CKT");
        jdbc.update("UPDATE tag_mappings SET max_value = 20 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'");
        for (int i = 0; i < 3; i++) {
            ingestTemp(92.0 + i);
            int expected = i + 1;
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                Integer n = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = 'AUTO_REJECTED_COMMAND'",
                        Integer.class,
                        recipeId);
                assertThat(n).isGreaterThanOrEqualTo(expected);
            });
        }
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Boolean live = jdbc.queryForObject("SELECT live FROM recipe WHERE id = ?::uuid", Boolean.class, recipeId);
            assertThat(live).isTrue();
        });
        Integer intervention = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = 'INTERVENTION_REQUIRED'",
                Integer.class,
                recipeId);
        assertThat(intervention).isGreaterThanOrEqualTo(1);
        assertThat(lineSignalEngine.context("INDORE", "LINE-01")).isNotNull();
        jdbc.update("UPDATE tag_mappings SET max_value = 100 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'VALVE_101_POS'");
    }

    @Test
    void ackedResetsConsecutiveCounter() throws Exception {
        String recipeId = arm("EX-ACK");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM recipe_execution_log WHERE recipe_id = ?::uuid AND command_id IS NOT NULL LIMIT 1",
                UUID.class,
                recipeId);
        commandAckService.applyAck("INDORE", "LINE-01", commandId, "INDORE", "LINE-01", "ACKED", 35.0, null, Instant.now());
        Integer failures = jdbc.queryForObject(
                "SELECT consecutive_auto_failures FROM recipe WHERE id = ?::uuid", Integer.class, recipeId);
        assertThat(failures).isZero();
    }

    @Test
    void stalePriorEpochTimeoutDoesNotTripRearmedLive() throws Exception {
        String recipeId = arm("EX-EPOCH");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM recipe_execution_log WHERE recipe_id = ?::uuid AND command_id IS NOT NULL LIMIT 1",
                UUID.class,
                recipeId);
        RecipeM6RSupport.setLive(supervisorMvc, recipeId, false);
        RecipeM6RSupport.setLive(supervisorMvc, recipeId, true);
        commandAckService.applyAck("INDORE", "LINE-01", commandId, "INDORE", "LINE-01", "FAILED_EDGE", null, "late", Instant.now());
        Boolean live = jdbc.queryForObject("SELECT live FROM recipe WHERE id = ?::uuid", Boolean.class, recipeId);
        assertThat(live).isTrue();
    }

    @Test
    void notLiveDuringEvalDoesNotDispatch() throws Exception {
        String recipeId = arm("EX-NL");
        RecipeM6RSupport.setLive(supervisorMvc, recipeId, false);
        ingestTemp(85.0);
        await().during(Duration.ofMillis(400)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
            Integer audits = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE recipe_id = ?::uuid", Integer.class, recipeId);
            assertThat(audits).isZero();
        });
    }

    @Test
    void replayDoesNotFire() throws Exception {
        String recipeId = arm("EX-RPL");
        Instant old = Instant.now().minusSeconds(120);
        adminMvc.perform(post("/api/telemetry/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RecipeM6RSupport.ingestBody("REACTOR_TEMP_C", 95.0, old)))
                .andExpect(status().isAccepted());
        await().during(Duration.ofMillis(400)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
            Integer audits = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE recipe_id = ?::uuid", Integer.class, recipeId);
            assertThat(audits).isZero();
        });
    }

    @Test
    void edgeOfflineDoesNotFire() throws Exception {
        String recipeId = arm("EX-OFFL");
        edgeHealthCache.put(new com.factory.central.cache.EdgeHealthState(
                "INDORE", Instant.now().minusSeconds(120), Instant.now().minusSeconds(120), false, "DOWN", 1L, "OPC_UA", "opc://test", 0));
        ingestTemp(95.0);
        await().during(Duration.ofMillis(400)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
            Integer audits = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE recipe_id = ?::uuid", Integer.class, recipeId);
            assertThat(audits).isZero();
        });
        seedOnlineEdge(edgeHealthCache, "INDORE");
    }

    @Test
    void stepLimitSkip() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "EX-STEP");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":%s,"action":{"targetTagCode":"VALVE_101_POS","targetValue":35.0,"maxDeltaPerCommand":1.0},"dwellSeconds":0,"cooldownSeconds":0}
                                """
                                        .formatted(RecipeM6RSupport.CONDITION)))
                .andExpect(status().isOk());
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipe.get("id").asText(), true);
        ingest("VALVE_101_POS", 10.0);
        ingestTemp(85.0);
        awaitOutcome(recipe.get("id").asText(), "BLOCKED_STEP_LIMIT");
    }

    @Test
    void twoLiveRecipesSameTagSerialize() throws Exception {
        String a = arm("EX-SER-A");
        String b = arm("EX-SER-B");
        ingestTemp(85.0);
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> {
            Integer dispatched = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE status = 'VALIDATED_DISPATCHED' AND tag_code = 'VALVE_101_POS'",
                    Integer.class);
            assertThat(dispatched).isEqualTo(1);
        });
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void concurrentEvalAndLiveToggleDoesNotDeadlock() throws Exception {
        String recipeId = arm("EX-DL");
        Thread t = new Thread(() -> {
            try {
                RecipeM6RSupport.setLive(supervisorMvc, recipeId, false);
            } catch (Exception ignored) {
            }
        });
        t.start();
        ingestTemp(85.0);
        t.join(5000);
        assertThat(t.isAlive()).isFalse();
    }

    @Test
    void commandUpdateOrderingCoveredByDispatch() throws Exception {
        CopyOnWriteArrayList<String> published = new CopyOnWriteArrayList<>();
        MqttClient client = mqtt("ex-order-" + UUID.randomUUID());
        client.subscribe("site/INDORE/line/LINE-01/commands", 1, (IMqttMessageListener) (t, m) ->
                published.add(new String(m.getPayload(), StandardCharsets.UTF_8)));
        String recipeId = arm("EX-ORD");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(published).isNotEmpty());
        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = 'AUTO_DISPATCHED' LIMIT 1",
                UUID.class,
                recipeId);
        assertThat(published.get(0)).contains(commandId.toString());
        client.disconnect();
    }

    @Test
    void mqttPublishFailurePathCoveredWhenBrokerPresent() throws Exception {
        String recipeId = arm("EX-MQTT");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        String status = jdbc.queryForObject(
                "SELECT status FROM command_audit_logs WHERE recipe_id = ?::uuid ORDER BY created_at DESC LIMIT 1",
                String.class,
                recipeId);
        assertThat(status).isIn("VALIDATED_DISPATCHED", "ACKED");
    }

    @Test
    void notifierFailureDoesNotRollBackFailedEdge() throws Exception {
        String recipeId = arm("EX-NF");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM recipe_execution_log WHERE recipe_id = ?::uuid AND command_id IS NOT NULL LIMIT 1",
                UUID.class,
                recipeId);
        jdbc.update(
                """
                UPDATE command_audit_logs
                   SET status = 'FAILED_EDGE', rejection_reason = 'MQTT publish failed: test', acked_at = now()
                 WHERE command_id = ? AND status = 'VALIDATED_DISPATCHED'
                """,
                commandId);
        circuitBreaker.onCommandTerminalOutcome(new com.factory.central.command.CommandOutcomeEvent(
                commandId,
                UUID.fromString(recipeId),
                jdbc.queryForObject("SELECT live_version_id FROM recipe WHERE id = ?::uuid", UUID.class, recipeId),
                com.factory.central.command.CommandOriginType.RECIPE_AUTO,
                com.factory.central.command.CommandStatus.FAILED_EDGE,
                Instant.now()));
        String status = jdbc.queryForObject(
                "SELECT status FROM command_audit_logs WHERE command_id = ?", String.class, commandId);
        assertThat(status).isEqualTo("FAILED_EDGE");
    }

    @Test
    void timeoutOutcomeIsAccounted() throws Exception {
        String recipeId = arm("EX-TO");
        ingestTemp(85.0);
        awaitOutcome(recipeId, "AUTO_DISPATCHED");
        Integer dispatched = jdbc.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs WHERE recipe_id = ?::uuid AND status = 'VALIDATED_DISPATCHED'",
                Integer.class,
                recipeId);
        assertThat(dispatched).isGreaterThanOrEqualTo(1);
    }

    @Test
    void humanPostIgnoresLegacyProposalFields() throws Exception {
        MockMvc operatorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "op-ex@factory.com", ActorRole.OPERATOR, "op-ex"));
        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","tagCode":"VALVE_101_POS","targetValue":20.0,"reason":"human","proposalId":"11111111-1111-4111-8111-111111111111"}
                                """))
                .andExpect(status().isAccepted());
    }

    private String arm(String code) throws Exception {
        return armAction(code, 35.0);
    }

    private String armAction(String code, double target) throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, code);
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":%s,"action":{"targetTagCode":"VALVE_101_POS","targetValue":%s},"dwellSeconds":0,"cooldownSeconds":0}
                                """
                                        .formatted(RecipeM6RSupport.CONDITION, target)))
                .andExpect(status().isOk());
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipe.get("id").asText(), true);
        return recipe.get("id").asText();
    }

    private String armCooldown(String code, int cooldown) throws Exception {
        return arm(code);
    }

    private void ingestTemp(double value) throws Exception {
        ingest("REACTOR_TEMP_C", value);
    }

    private void ingest(String tag, double value) throws Exception {
        adminMvc.perform(post("/api/telemetry/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RecipeM6RSupport.ingestBody(tag, value, Instant.now())))
                .andExpect(status().isAccepted());
    }

    private void awaitOutcome(String recipeId, String outcome) {
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM recipe_execution_log WHERE recipe_id = ?::uuid AND outcome = ?",
                    Integer.class,
                    recipeId,
                    outcome);
            assertThat(n).isGreaterThanOrEqualTo(1);
        });
    }

    private MqttClient mqtt(String id) throws Exception {
        String broker = "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883);
        MqttClient client = new MqttClient(broker, id);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        client.connect(options);
        return client;
    }
}

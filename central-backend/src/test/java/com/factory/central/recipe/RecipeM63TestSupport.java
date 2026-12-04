package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.awaitility.Awaitility;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

abstract class RecipeM63TestSupport extends RecipeM61TestSupport {

    static void awaitExecLogCount(JdbcTemplate jdbc, UUID batchId, long expected, Duration timeout) {
        Awaitility.await().atMost(timeout).until(() -> countExecLogs(jdbc, batchId) == expected);
    }

    static long countExecLogs(JdbcTemplate jdbc, UUID batchId) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule_execution_log WHERE batch_run_id = ?", Long.class, batchId);
        return c == null ? 0 : c;
    }

    static long countExecLogsWithOutcome(JdbcTemplate jdbc, UUID batchId, String outcome) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule_execution_log WHERE batch_run_id = ? AND outcome = ?",
                Long.class,
                batchId,
                outcome);
        return c == null ? 0 : c;
    }

    static long countProposals(JdbcTemplate jdbc, UUID batchId, String status) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_command_proposal WHERE batch_run_id = ? AND status = ?",
                Long.class,
                batchId,
                status);
        return c == null ? 0 : c;
    }

    static long countAuditLogs(JdbcTemplate jdbc) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class);
        return c == null ? 0 : c;
    }

    static MqttCommandTap attachMqttCommandTap(String brokerUrl) throws Exception {
        MqttClient client = new MqttClient(brokerUrl, "m63-cmd-" + UUID.randomUUID());
        MqttConnectOptions opts = new MqttConnectOptions();
        opts.setAutomaticReconnect(true);
        opts.setCleanSession(true);
        client.connect(opts);
        CopyOnWriteArrayList<String> payloads = new CopyOnWriteArrayList<>();
        client.subscribe(
                "site/INDORE/line/LINE-01/commands",
                1,
                (IMqttMessageListener) (topic, message) -> payloads.add(new String(message.getPayload())));
        return new MqttCommandTap(client, payloads);
    }

    static String brokerUrl(org.testcontainers.containers.GenericContainer<?> mosquitto) {
        return "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883);
    }

    static void ingestTemp(
            MockMvc mvc, ObjectMapper mapper, double value, String quality, Instant sourceTs, Instant batchTs)
            throws Exception {
        String body =
                """
                {
                  "siteId":"INDORE","lineId":"LINE-01",
                  "timestamp":"%s",
                  "readings":[
                    {"tagCode":"REACTOR_TEMP_C","value":%s,"quality":"%s","sourceTimestamp":"%s"}
                  ]
                }
                """
                        .formatted(batchTs, value, quality, sourceTs);
        mvc.perform(post("/api/telemetry/ingest").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted());
    }

    static void ingestTag(
            MockMvc mvc, String tagCode, double value, String quality, Instant sourceTs, Instant batchTs)
            throws Exception {
        String body =
                """
                {
                  "siteId":"INDORE","lineId":"LINE-01",
                  "timestamp":"%s",
                  "readings":[
                    {"tagCode":"%s","value":%s,"quality":"%s","sourceTimestamp":"%s"}
                  ]
                }
                """
                        .formatted(batchTs, tagCode, value, quality, sourceTs);
        mvc.perform(post("/api/telemetry/ingest").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted());
    }

    /** Linear ramp: 8 points, 1 Hz, base value + i * slope. */
    static void ingestLinearRamp(MockMvc mvc, double base, double slope, Instant start) throws Exception {
        StringBuilder readings = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            Instant ts = start.plusSeconds(i);
            double v = base + i * slope;
            if (i > 0) {
                readings.append(',');
            }
            readings.append(
                    """
                    {"tagCode":"REACTOR_TEMP_C","value":%s,"quality":"GOOD","sourceTimestamp":"%s"}
                    """
                            .formatted(v, ts));
        }
        String body =
                """
                {"siteId":"INDORE","lineId":"LINE-01","timestamp":"%s","readings":[%s]}
                """
                        .formatted(start, readings);
        mvc.perform(post("/api/telemetry/ingest").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted());
    }

    static ApprovedRecipeContext createApprovedRecipeWithPhase(MockMvc adminMvc, MockMvc admin2Mvc, ObjectMapper mapper)
            throws Exception {
        MvcResult recipe = adminMvc
                .perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M63-ENG","name":"M63 Engine"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = mapper.readTree(recipe.getResponse().getContentAsString()).get("id").asText();
        String recipeCode = mapper.readTree(recipe.getResponse().getContentAsString()).get("code").asText();
        MvcResult version = adminMvc
                .perform(post("/api/recipes/" + recipeId + "/versions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode versionJson = mapper.readTree(version.getResponse().getContentAsString());
        String versionId = versionJson.get("id").asText();
        int versionNumber = versionJson.get("versionNumber").asInt();
        MvcResult phase = adminMvc
                .perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"P1","name":"Run",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":40.0}],
                                  "allowedManipulatedTags":["REACTOR_TEMP_SP"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String phaseId = mapper.readTree(phase.getResponse().getContentAsString()).get("id").asText();
        return new ApprovedRecipeContext(recipeId, recipeCode, versionId, versionNumber, phaseId);
    }

    static String addRule(MockMvc adminMvc, String versionId, String phaseId, String body) throws Exception {
        String payload = body.replace("__PHASE_ID__", phaseId);
        MvcResult result = adminMvc
                .perform(post("/api/recipes/versions/" + versionId + "/rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return new ObjectMapper().readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    static void approveVersion(MockMvc admin2Mvc, String versionId) throws Exception {
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isOk());
    }

    static String startRunningBatch(MockMvc operatorMvc, ObjectMapper mapper, String versionId, String batchCode)
            throws Exception {
        MvcResult created = operatorMvc
                .perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","recipeVersionId":"%s",
                                  "batchCode":"%s","startImmediately":true
                                }
                                """
                                        .formatted(versionId, batchCode)))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
    }

    static void assertV17AppendOnlyTriggers(JdbcTemplate jdbc, UUID batchId, UUID approvedRuleId) {
        try {
            jdbc.update("UPDATE recipe_rule_execution_log SET detail = 'hack' WHERE batch_run_id = ?", batchId);
            throw new AssertionError("expected append-only trigger to block execution log update");
        } catch (Exception ex) {
            // expected
        }
        try {
            jdbc.update("UPDATE recipe_rule SET name = 'mutated' WHERE id = ?", approvedRuleId);
            throw new AssertionError("expected immutability trigger to block approved recipe_rule update");
        } catch (Exception ex) {
            // expected
        }
    }

    static void assertOriginImmutability(JdbcTemplate jdbc, UUID commandId) {
        try {
            jdbc.update(
                    "UPDATE command_audit_logs SET origin_type = 'OPERATOR' WHERE command_id = ?", commandId);
            throw new AssertionError("expected immutability trigger to block origin_type update");
        } catch (Exception ex) {
            // expected
        }
    }

    record ApprovedRecipeContext(
            String recipeId, String recipeCode, String versionId, int versionNumber, String phaseId) {}

    record MqttCommandTap(MqttClient client, CopyOnWriteArrayList<String> payloads) implements AutoCloseable {
        int size() {
            return payloads.size();
        }

        @Override
        public void close() throws Exception {
            if (client.isConnected()) {
                client.disconnect();
            }
            client.close();
        }
    }
}
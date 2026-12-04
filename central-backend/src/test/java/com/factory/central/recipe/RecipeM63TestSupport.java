package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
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

    static void clearReactorSpInletInterlock(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        jdbc.update(
                """
                UPDATE tag_mappings
                   SET interlock_rule_key = NULL
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'REACTOR_TEMP_SP'
                """);
    }

    static void seedReactorSpInletInterlock(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        jdbc.update(
                """
                UPDATE tag_mappings
                   SET interlock_rule_key = ?
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'REACTOR_TEMP_SP'
                """,
                com.factory.central.command.InletValveOpenInterlockRule.KEY);
    }

    static void ensureReactorSpInletInterlockViaApi(MockMvc adminMvc, ObjectMapper mapper) throws Exception {
        JsonNode tags = mapper.readTree(adminMvc
                .perform(get("/api/registry/tags")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        JsonNode sp = null;
        for (JsonNode tag : tags) {
            if ("REACTOR_TEMP_SP".equals(tag.get("tagCode").asText())) {
                sp = tag;
                break;
            }
        }
        if (sp == null) {
            throw new AssertionError("REACTOR_TEMP_SP not found in registry");
        }
        adminMvc.perform(put("/api/registry/tags/" + sp.get("id").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(reactorSpRegistryPutBody(sp))))
                .andExpect(status().isOk());
    }

    private static java.util.Map<String, Object> reactorSpRegistryPutBody(JsonNode sp) {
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
        body.put(
                "warningLow",
                sp.get("warningLow").isNull() ? null : sp.get("warningLow").asDouble());
        body.put(
                "warningHigh",
                sp.get("warningHigh").isNull() ? null : sp.get("warningHigh").asDouble());
        body.put(
                "criticalLow",
                sp.get("criticalLow").isNull() ? null : sp.get("criticalLow").asDouble());
        body.put(
                "criticalHigh",
                sp.get("criticalHigh").isNull() ? null : sp.get("criticalHigh").asDouble());
        body.put("interlockRuleKey", com.factory.central.command.InletValveOpenInterlockRule.KEY);
        return body;
    }

    static void reconcileIndoreLineAfterPurge(com.factory.central.recipe.signal.BatchSignalEngine engine) {
        if (engine != null) {
            engine.reconcileLine("INDORE", "LINE-01", engine.nextLifecycleSeq(), true);
        }
    }

    static void purgeRecipeDomainAndReconcile(
            JdbcTemplate jdbc, com.factory.central.recipe.signal.BatchSignalEngine engine) {
        purgeRecipeData(jdbc);
        reconcileIndoreLineAfterPurge(engine);
    }

    static void completeActiveBatchesOnIndoreLine(MockMvc operatorMvc, JdbcTemplate jdbc) throws Exception {
        for (String batchId :
                jdbc.queryForList(
                        "SELECT id::text FROM batch_run WHERE site_id = 'INDORE' AND line_id = 'LINE-01'"
                                + " AND status IN ('RUNNING', 'PAUSED')",
                        String.class)) {
            operatorMvc
                    .perform(post("/api/batches/" + batchId + "/complete")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn();
        }
    }

    static void cleanupIndoreLineAfterTest(
            MockMvc operatorMvc, JdbcTemplate jdbc, com.factory.central.recipe.signal.BatchSignalEngine engine)
            throws Exception {
        completeActiveBatchesOnIndoreLine(operatorMvc, jdbc);
        reconcileIndoreLineAfterPurge(engine);
    }

    static void ackDispatchedSpCommands(JdbcTemplate jdbc) {
        jdbc.update(
                "UPDATE command_audit_logs SET status = 'ACKED', acked_at = now() "
                        + "WHERE status = 'VALIDATED_DISPATCHED' AND tag_code = 'REACTOR_TEMP_SP'");
    }

    static void awaitNoInFlightReactorSpCommands(JdbcTemplate jdbc, Duration timeout) {
        Awaitility.await()
                .atMost(timeout)
                .until(() -> {
                    Long pending = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM command_audit_logs WHERE tag_code = 'REACTOR_TEMP_SP'"
                                    + " AND status = 'VALIDATED_DISPATCHED'",
                            Long.class);
                    return pending != null && pending == 0;
                });
    }

    static void awaitExecLogCount(JdbcTemplate jdbc, UUID batchId, long expected, Duration timeout) {
        awaitExecLogCount(jdbc, batchId, expected, timeout, null);
    }

    static void awaitExecLogCount(
            JdbcTemplate jdbc,
            UUID batchId,
            long expected,
            Duration timeout,
            com.factory.central.recipe.signal.BatchSignalEngine batchSignalEngine) {
        try {
            Awaitility.await().atMost(timeout).until(() -> countExecLogs(jdbc, batchId) == expected);
        } catch (org.awaitility.core.ConditionTimeoutException timeoutEx) {
            throw new AssertionError(
                    "Expected " + expected + " execution logs but saw " + countExecLogs(jdbc, batchId) + "; "
                            + dumpM63RecipeState(jdbc, batchId, batchSignalEngine),
                    timeoutEx);
        }
    }

    static long countExecLogs(JdbcTemplate jdbc, UUID batchId) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule_execution_log WHERE batch_run_id = ?", Long.class, batchId);
        return c == null ? 0 : c;
    }

    static String dumpM63RecipeState(
            JdbcTemplate jdbc,
            UUID batchId,
            com.factory.central.recipe.signal.BatchSignalEngine batchSignalEngine) {
        var execRows = jdbc.queryForList(
                "SELECT outcome, detail, execution_mode FROM recipe_rule_execution_log WHERE batch_run_id = ? ORDER BY triggered_at",
                batchId);
        var auditsForBatch = jdbc.queryForList(
                "SELECT origin_type, status, batch_run_id::text AS batch_id, tag_code FROM command_audit_logs WHERE batch_run_id = ?",
                batchId);
        Long recipeAutoGlobal = jdbc.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs WHERE origin_type = 'RECIPE_AUTO'", Long.class);
        Long recipeAutoBatch = jdbc.queryForObject(
                "SELECT COUNT(*) FROM command_audit_logs WHERE origin_type = 'RECIPE_AUTO' AND batch_run_id = ?",
                Long.class,
                batchId);
        String signals = "n/a";
        if (batchSignalEngine != null) {
            try {
                signals = batchSignalEngine.getLiveSignals(batchId, "REACTOR_TEMP_C").toString();
            } catch (Exception ex) {
                signals = "getLiveSignals failed: " + ex.getMessage();
            }
        }
        return "recipe_rule_execution_log="
                + execRows
                + "; command_audit_logs(batch)="
                + auditsForBatch
                + "; RECIPE_AUTO global="
                + recipeAutoGlobal
                + " batch="
                + recipeAutoBatch
                + "; BatchSignalEngine[REACTOR_TEMP_C]="
                + signals;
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

    /** Linear ramp: {@code points} samples, 1 Hz, base value + i * slope. */
    static void ingestLinearRamp(MockMvc mvc, double base, double slope, Instant start) throws Exception {
        ingestLinearRamp(mvc, base, slope, start, 8);
    }

    static void ingestLinearRamp(MockMvc mvc, double base, double slope, Instant start, int points)
            throws Exception {
        StringBuilder readings = new StringBuilder();
        for (int i = 0; i < points; i++) {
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
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M63-ENG-%s","name":"M63 Engine"}
                                """
                                        .formatted(UuidCreator.getTimeOrderedEpoch())))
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
                .andReturn();
        int status = result.getResponse().getStatus();
        if (status != 201) {
            throw new AssertionError(
                    "Expected HTTP 201 Created but was " + status + ": " + result.getResponse().getContentAsString());
        }
        return new ObjectMapper().readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    static void approveVersion(MockMvc admin2Mvc, String versionId) throws Exception {
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isOk());
    }

    static String startRunningBatch(MockMvc operatorMvc, ObjectMapper mapper, String versionId, String batchCode)
            throws Exception {
        return startRunningBatch(operatorMvc, mapper, versionId, batchCode, null);
    }

    static String startRunningBatch(
            MockMvc operatorMvc,
            ObjectMapper mapper,
            String versionId,
            String batchCode,
            com.factory.central.recipe.signal.BatchSignalEngine engine)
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
        String batchId = mapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
        if (engine != null) {
            engine.reconcileLine("INDORE", "LINE-01", engine.nextLifecycleSeq(), false);
        }
        return batchId;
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
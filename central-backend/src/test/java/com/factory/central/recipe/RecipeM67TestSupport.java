package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.BatchAiM64TestSupport;
import com.github.f4b6a3.uuid.UuidCreator;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

abstract class RecipeM67TestSupport extends RecipeM63TestSupport {

    static String backtestPath(String versionId, String batchRunId) {
        return "/api/recipes/versions/" + versionId + "/backtest?batchRunId=" + batchRunId;
    }

    static void completeBatch(MockMvc operatorMvc, String batchId) throws Exception {
        operatorMvc.perform(post("/api/batches/" + batchId + "/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
    }

    static String createDraftVersion(MockMvc adminMvc, String recipeId, ObjectMapper mapper) throws Exception {
        MvcResult version = adminMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(version.getResponse().getContentAsString()).get("id").asText();
    }

    static String addPhaseP1(MockMvc adminMvc, String versionId, ObjectMapper mapper) throws Exception {
        MvcResult phase = adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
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
        return mapper.readTree(phase.getResponse().getContentAsString()).get("id").asText();
    }

    static CompletedBatchSeed seedCompletedBatchWithRamp(
            MockMvc adminMvc,
            MockMvc admin2Mvc,
            MockMvc operatorMvc,
            ObjectMapper mapper,
            Instant ignoredT0)
            throws Exception {
        ApprovedRecipeContext v1 = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, mapper);
        approveVersion(admin2Mvc, v1.versionId());
        String batchId = startRunningBatch(operatorMvc, mapper, v1.versionId(), "M67-" + UuidCreator.getTimeOrderedEpoch());
        Instant t0 = Instant.now();
        for (int i = 0; i < 20; i++) {
            Instant ts = t0.plusSeconds(i);
            double temp = 51.0 + i * 1.1;
            ingestTemp(adminMvc, mapper, temp, "GOOD", ts, ts);
            ingestTag(adminMvc, "REACTOR_TEMP_SP", 35.0 + i * 0.2, "GOOD", ts, ts);
        }
        Instant gap = t0.plusSeconds(20);
        ingestTemp(adminMvc, mapper, 62.0, "BAD", gap, gap);
        Instant afterGap = gap.plusSeconds(120);
        ingestTemp(adminMvc, mapper, 63.0, "GOOD", afterGap, afterGap);
        ingestTag(adminMvc, "REACTOR_TEMP_SP", 40.0, "BAD", afterGap.minusSeconds(1), afterGap.minusSeconds(1));
        ingestTag(adminMvc, "REACTOR_TEMP_SP", 41.0, "GOOD", afterGap, afterGap);
        completeBatch(operatorMvc, batchId);
        return new CompletedBatchSeed(v1.recipeId(), v1.versionId(), batchId);
    }

    static double counterTotal(MeterRegistry registry, String name) {
        return registry.find(name).counters().stream().mapToDouble(c -> c.count()).sum();
    }

    static long tableCount(JdbcTemplate jdbc, String table) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return c == null ? 0 : c;
    }

    record CompletedBatchSeed(String recipeId, String approvedVersionId, String batchRunId) {}

    /** Heat/hold recipe with a live SHADOW rule on {@code REACTOR_TEMP_C} for observability tests. */
    static BatchAiM64TestSupport.M64RecipeSetup createHeatHoldWithShadowRule(
            MockMvc adminMvc, MockMvc admin2Mvc, ObjectMapper mapper) throws Exception {
        String code = "M67-OBS-" + UuidCreator.getTimeOrderedEpoch();
        var recipeRes = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"%s","name":"M67 Obs"}
                                """
                                        .formatted(code)))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = mapper.readTree(recipeRes.getResponse().getContentAsString()).get("id").asText();
        var versionRes = adminMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId = mapper.readTree(versionRes.getResponse().getContentAsString()).get("id").asText();
        var heatRes = adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"HEAT","name":"Heat",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":80.0,"tolerance":2.0}],
                                  "allowedManipulatedTags":["VALVE_101_POS"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        java.util.UUID heatPhaseId =
                java.util.UUID.fromString(mapper.readTree(heatRes.getResponse().getContentAsString()).get("id").asText());
        var holdRes = adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":2,"phaseCode":"HOLD","name":"Hold",
                                  "targetSetpoints":[],"allowedManipulatedTags":[]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        java.util.UUID holdPhaseId =
                java.util.UUID.fromString(mapper.readTree(holdRes.getResponse().getContentAsString()).get("id").asText());
        RecipeM63TestSupport.addRule(adminMvc, versionId, heatPhaseId.toString(), """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "obs-live-shadow",
                  "name": "Obs live shadow",
                  "priority": 5,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 49.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """);
        RecipeM63TestSupport.approveVersion(admin2Mvc, versionId);
        return new BatchAiM64TestSupport.M64RecipeSetup(versionId, heatPhaseId, holdPhaseId);
    }
}
package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.ActorRepository;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.batchai.BatchAiM64TestSupport.BatchIds;
import com.factory.central.batchai.BatchAiM64TestSupport.M64RecipeSetup;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.recipe.signal.BatchSignalMetricWriter;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        properties = {
            "app.scheduling.enabled=false",
            "app.batchai.extraction.lifecycle-listener-enabled=false"
        })
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M64")
@Tag("SF-M64-03")
class BatchDriftSnapshotIT extends BatchAiM64TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private SiteRepository siteRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LatestTagCache latestTagCache;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private BatchSignalMetricWriter metricWriter;

    private MockMvc adminMvc;
    private MockMvc operatorMvc;
    private M64RecipeSetup recipe;
    private String goldenProfileId;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        siteRepository.findById("INDORE").ifPresent(site -> {
            site.apply(
                    site.getName(),
                    site.getTimezone(),
                    RegistryLifecycle.ACTIVE,
                    site.getSiteLabel(),
                    site.getLineLabel());
            siteRepository.save(site);
        });
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        operatorMvc = operatorMvc(springMvc, ctx, actorRepository, passwordEncoder);
        recipe = createHeatHoldRecipe(
                adminMvc,
                mvc(
                        ctx,
                        seedAndLogin(
                                springMvc,
                                ctx,
                                actorRepository,
                                passwordEncoder,
                                "admin2-m64-drift@factory.com",
                                ActorRole.ONBOARDING_ADMIN,
                                "admin2-m64-drift")),
                objectMapper);
        goldenProfileId = seedActiveGoldenProfile();
    }

    @Test
    void nominalDriftComputesZScoresAndZeroVarianceTag() throws Exception {
        BatchIds running = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "B-M64-DRIFT-RUN");
        seedLiveTags(80.0, 52.0, "GOOD");
        ingestValidReactorSignalSamples();
        seedLiveTags(81.0, 52.0, "GOOD");
        metricWriter.flushNow();

        MvcResult drift = viewerMvc(springMvc, ctx, actorRepository, passwordEncoder)
                .perform(get("/api/batch-ai/batches/" + running.batchIdText() + "/drift"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driftReliable").value(true))
                .andReturn();
        String body = drift.getResponse().getContentAsString();
        assertThat(body).doesNotContain("NaN").doesNotContain("Infinity");

        JsonNode root = objectMapper.readTree(body);
        JsonNode reactor = findTag(root, "REACTOR_TEMP_C");
        JsonNode reactorValue = reactor.get("value");
        assertThat(reactorValue.get("liveValue").asDouble()).isEqualTo(81.0);
        assertThat(reactorValue.get("zScore").isNull()).isFalse();
        double p10 = reactorValue.get("p10").asDouble();
        double p50 = reactorValue.get("p50").asDouble();
        double p90 = reactorValue.get("p90").asDouble();
        double robustSigma = (p90 - p10) / 2.5631031311;
        double expectedZ = (reactorValue.get("liveValue").asDouble() - p50) / robustSigma;
        assertThat(reactorValue.get("zScore").asDouble()).isCloseTo(expectedZ, within(1e-6));

        JsonNode valve = findTag(root, "VALVE_101_POS");
        assertThat(valve.get("value").get("varianceStatus").asText()).isEqualTo("ZERO_VARIANCE");
        assertThat(valve.get("value").get("zScore").isNull()).isTrue();
        assertThat(valve.get("value").get("deltaFromMedian").asDouble()).isEqualTo(2.0);
    }

    @Test
    void offlineEdgeAndWarmingSignalSuppressDrift() throws Exception {
        BatchIds running = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "B-M64-DRIFT-WU");
        Instant now = Instant.now();
        edgeHealthCache.put(new EdgeHealthState("INDORE", now, now.minusSeconds(600), false, "DOWN", 1L, "OPC_UA", "opc://test", 0));
        seedLiveTags(81.0, 50.0, "GOOD");

        viewerMvc(springMvc, ctx, actorRepository, passwordEncoder)
                .perform(get("/api/batch-ai/batches/" + running.batchIdText() + "/drift"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driftReliable").value(false))
                .andExpect(jsonPath("$.suppressedReason").value("EDGE_OFFLINE"));

        seedOnlineEdge(edgeHealthCache, "INDORE");
        viewerMvc(springMvc, ctx, actorRepository, passwordEncoder)
                .perform(get("/api/batch-ai/batches/" + running.batchIdText() + "/drift"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driftReliable").value(false));
    }

    @Test
    void deactivatedGoldenAndCompletedBatchRejected() throws Exception {
        adminMvc.perform(post("/api/batch-ai/golden-profiles/" + goldenProfileId + "/deactivate"))
                .andExpect(status().isOk());
        BatchIds running = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "B-M64-DRIFT-NP");
        seedLiveTags(80.0, 50.0, "GOOD");
        ingestValidReactorSignalSamples();
        metricWriter.flushNow();

        viewerMvc(springMvc, ctx, actorRepository, passwordEncoder)
                .perform(get("/api/batch-ai/batches/" + running.batchIdText() + "/drift"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NO_ACTIVE_GOLDEN_PROFILE"));

        adminMvc.perform(post("/api/batch-ai/golden-profiles/" + goldenProfileId + "/activate"))
                .andExpect(status().isOk());
        completeBatch(operatorMvc, running.batchIdText());

        viewerMvc(springMvc, ctx, actorRepository, passwordEncoder)
                .perform(get("/api/batch-ai/batches/" + running.batchIdText() + "/drift"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BATCH_NOT_ACTIVE_FOR_DRIFT"));
    }

    private String seedActiveGoldenProfile() throws Exception {
        UUID b1 = seedCompletedGoldenBatch("B-M64-DG1", 78.0, 50.0, 100.0);
        UUID b2 = seedCompletedGoldenBatch("B-M64-DG2", 80.0, 50.0, 120.0);
        UUID b3 = seedCompletedGoldenBatch("B-M64-DG3", 84.0, 50.0, 140.0);
        MvcResult created = adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipe.recipeVersionId()),
                                "M64-Drift-Golden",
                                List.of(b1, b2, b3),
                                true)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
    }

    private UUID seedCompletedGoldenBatch(String code, double tempMean, double valveMean, double duration)
            throws Exception {
        BatchIds ids = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), code);
        transitionToPhase(operatorMvc, ids.batchIdText(), recipe.holdPhaseId());
        completeBatch(operatorMvc, ids.batchIdText());
        String telemetry = telemetryStatsJson(tempMean, valveMean, duration);
        insertFinalizedPhaseSummary(
                jdbc,
                ids.batchId(),
                UUID.fromString(recipe.recipeVersionId()),
                recipe.heatPhaseId(),
                "HEAT",
                1,
                duration,
                tempMean,
                telemetry,
                null);
        insertFinalizedPhaseSummary(
                jdbc,
                ids.batchId(),
                UUID.fromString(recipe.recipeVersionId()),
                recipe.holdPhaseId(),
                "HOLD",
                2,
                10.0,
                tempMean,
                telemetry,
                null);
        jdbc.update("UPDATE batch_run SET status = 'COMPLETED', ended_at = now() WHERE id = ?::uuid", ids.batchId());
        return ids.batchId();
    }

    private void seedLiveTags(double reactorTemp, double valvePos, String quality) {
        Instant ts = Instant.now();
        latestTagCache.put(LatestTagState.initial(
                "INDORE", "LINE-01", "REACTOR_TEMP_C", reactorTemp, quality, ts, AlarmSeverity.NONE, null));
        latestTagCache.put(LatestTagState.initial(
                "INDORE", "LINE-01", "VALVE_101_POS", valvePos, quality, ts, AlarmSeverity.NONE, null));
    }

    private void ingestValidReactorSignalSamples() throws Exception {
        Instant base = Instant.now().minusSeconds(12);
        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                "/api/telemetry/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01",
                                  "timestamp":"%s",
                                  "readings":[
                                    {"tagCode":"REACTOR_TEMP_C","value":79.0,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"REACTOR_TEMP_C","value":79.5,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"REACTOR_TEMP_C","value":80.0,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"REACTOR_TEMP_C","value":80.5,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"REACTOR_TEMP_C","value":81.0,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"VALVE_101_POS","value":50.0,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"VALVE_101_POS","value":50.5,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"VALVE_101_POS","value":51.0,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"VALVE_101_POS","value":51.5,"quality":"GOOD","sourceTimestamp":"%s"},
                                    {"tagCode":"VALVE_101_POS","value":52.0,"quality":"GOOD","sourceTimestamp":"%s"}
                                  ]
                                }
                                """
                                        .formatted(
                                                base,
                                                base,
                                                base.plusSeconds(2),
                                                base.plusSeconds(4),
                                                base.plusSeconds(6),
                                                base.plusSeconds(8),
                                                base,
                                                base.plusSeconds(2),
                                                base.plusSeconds(4),
                                                base.plusSeconds(6),
                                                base.plusSeconds(8))))
                .andExpect(status().isAccepted());
    }

    private static JsonNode findTag(JsonNode root, String tagCode) {
        for (JsonNode tag : root.get("tags")) {
            if (tagCode.equals(tag.get("tagCode").asText())) {
                return tag;
            }
        }
        throw new IllegalArgumentException("tag not found: " + tagCode);
    }
}
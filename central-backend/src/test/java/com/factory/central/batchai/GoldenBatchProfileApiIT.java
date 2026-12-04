package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.BatchAiM64TestSupport.BatchIds;
import com.factory.central.batchai.BatchAiM64TestSupport.M64RecipeSetup;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
@Tag("SF-M64-02")
class GoldenBatchProfileApiIT extends BatchAiM64TestSupport {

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

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;
    private M64RecipeSetup recipeV1;
    private UUID batch1;
    private UUID batch2;
    private UUID batch3;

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
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        viewerMvc = viewerMvc(springMvc, ctx, actorRepository, passwordEncoder);
        operatorMvc = operatorMvc(springMvc, ctx, actorRepository, passwordEncoder);
        supervisorMvc = supervisorMvc(springMvc, ctx, actorRepository, passwordEncoder);
        recipeV1 = createHeatHoldRecipe(
                adminMvc,
                mvc(
                        ctx,
                        seedAndLogin(
                                springMvc,
                                ctx,
                                actorRepository,
                                passwordEncoder,
                                "admin2-m64-gp@factory.com",
                                ActorRole.ONBOARDING_ADMIN,
                                "admin2-m64-gp")),
                objectMapper);
        double[] means = {78.0, 80.0, 84.0};
        double[] durations = {100.0, 120.0, 140.0};
        batch1 = seedCompletedBatch("B-M64-G1", means[0], durations[0]);
        batch2 = seedCompletedBatch("B-M64-G2", means[1], durations[1]);
        batch3 = seedCompletedBatch("B-M64-G3", means[2], durations[2]);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM batch_phase_summary WHERE phase_code = 'HEAT' AND extraction_status = 'FINALIZED'",
                        Integer.class))
                .isEqualTo(3);
    }

    @Test
    void adminCreatesGoldenProfileAndRbacEnforced() throws Exception {
        List<String> heatTelemetry = jdbc.query(
                """
                SELECT telemetry_stats_jsonb::text FROM batch_phase_summary
                 WHERE phase_code = 'HEAT' AND extraction_status = 'FINALIZED'
                 ORDER BY batch_run_id
                """,
                (rs, row) -> rs.getString(1));
        assertThat(objectMapper.readTree(heatTelemetry.get(0)).get("REACTOR_TEMP_C").get("mean").asDouble())
                .isEqualTo(78.0);
        assertThat(objectMapper.readTree(heatTelemetry.get(1)).get("REACTOR_TEMP_C").get("mean").asDouble())
                .isEqualTo(80.0);
        assertThat(objectMapper.readTree(heatTelemetry.get(2)).get("REACTOR_TEMP_C").get("mean").asDouble())
                .isEqualTo(84.0);

        MvcResult created = adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "M64-Golden-A",
                                List.of(batch1, batch2, batch3),
                                true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.approvedBy").value(AuthTestSupport.ADMIN_ID))
                .andReturn();
        JsonNode heatPhase = findPhaseEnvelope(created, "HEAT");
        assertThat(heatPhase.get("tags").get("REACTOR_TEMP_C").get("value").get("p10").asDouble())
                .isEqualTo(78.4);
        assertThat(heatPhase.get("tags").get("REACTOR_TEMP_C").get("value").get("p50").asDouble())
                .isEqualTo(80.0);
        assertThat(heatPhase.get("tags").get("REACTOR_TEMP_C").get("value").get("p90").asDouble())
                .isEqualTo(83.2);
        assertThat(heatPhase.get("durationSec").get("p10").asDouble()).isEqualTo(104.0);
        assertThat(heatPhase.get("durationSec").get("p50").asDouble()).isEqualTo(120.0);
        assertThat(heatPhase.get("durationSec").get("p90").asDouble()).isEqualTo(136.0);
        String profileA = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("id")
                .asText();

        MvcResult profileB = adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "M64-Golden-B",
                                List.of(batch1, batch2, batch3),
                                true)))
                .andExpect(status().isCreated())
                .andReturn();
        String profileBId = objectMapper
                .readTree(profileB.getResponse().getContentAsString())
                .get("id")
                .asText();

        adminMvc.perform(get("/api/batch-ai/golden-profiles")
                        .param("recipeVersionId", recipeV1.recipeVersionId())
                        .param("activeOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(profileBId));

        adminMvc.perform(post("/api/batch-ai/golden-profiles/" + profileA + "/activate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        viewerMvc.perform(get("/api/batch-ai/golden-profiles")
                        .param("recipeVersionId", recipeV1.recipeVersionId()))
                .andExpect(status().isOk());
        operatorMvc.perform(get("/api/batch-ai/golden-profiles")
                        .param("recipeVersionId", recipeV1.recipeVersionId()))
                .andExpect(status().isOk());
        supervisorMvc.perform(get("/api/batch-ai/golden-profiles")
                        .param("recipeVersionId", recipeV1.recipeVersionId()))
                .andExpect(status().isOk());

        operatorMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "denied",
                                List.of(batch1),
                                false)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        unauthenticatedMvc(ctx).perform(get("/api/batch-ai/golden-profiles")
                        .param("recipeVersionId", recipeV1.recipeVersionId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void goldenSourceValidationAndNameConflict() throws Exception {
        BatchIds running =
                startRunningBatch(operatorMvc, objectMapper, recipeV1.recipeVersionId(), "B-M64-RUN");
        adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "invalid-sources",
                                List.of(running.batchId()),
                                false)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("GOLDEN_SOURCE_BATCH_INVALID"))
                .andExpect(jsonPath("$.fieldErrors").isArray());

        operatorMvc.perform(post("/api/batches/" + running.batchIdText() + "/abort")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        M64RecipeSetup otherRecipe = createHeatHoldRecipe(
                adminMvc,
                mvc(
                        ctx,
                        seedAndLogin(
                                springMvc,
                                ctx,
                                actorRepository,
                                passwordEncoder,
                                "admin2-m64-gp2@factory.com",
                                ActorRole.ONBOARDING_ADMIN,
                                "admin2-m64-gp2")),
                objectMapper);
        UUID completedOther = seedCompletedBatchOnVersion(otherRecipe, "B-M64-V2", 81.0, 110.0);
        adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "cross-version",
                                List.of(completedOther),
                                false)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("GOLDEN_SOURCE_BATCH_INVALID"));

        adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "dup-name",
                                List.of(batch1, batch2, batch3),
                                false)))
                .andExpect(status().isCreated());

        adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "dup-name",
                                List.of(batch1, batch2, batch3),
                                false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GOLDEN_PROFILE_NAME_EXISTS"));

        UUID incomplete = seedCompletedBatch("B-M64-INCOMPLETE", 79.0, 100.0);
        jdbc.update(
                "DELETE FROM batch_phase_summary WHERE batch_run_id = ?::uuid AND phase_id = ?::uuid",
                incomplete,
                recipeV1.holdPhaseId());
        adminMvc.perform(post("/api/batch-ai/golden-profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldenCreateBody(
                                UUID.fromString(recipeV1.recipeVersionId()),
                                "missing-summary",
                                List.of(incomplete),
                                false)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("GOLDEN_SOURCE_BATCH_INVALID"));
    }

    private UUID seedCompletedBatch(String code, double mean, double duration) throws Exception {
        return seedCompletedBatchOnVersion(recipeV1, code, mean, duration);
    }

    private UUID seedCompletedBatchOnVersion(M64RecipeSetup setup, String code, double mean, double duration)
            throws Exception {
        BatchIds ids = startRunningBatch(operatorMvc, objectMapper, setup.recipeVersionId(), code);
        transitionToPhase(operatorMvc, ids.batchIdText(), setup.holdPhaseId());
        completeBatch(operatorMvc, ids.batchIdText());
        String telemetry = telemetryStatsJson(mean, null, duration);
        insertFinalizedPhaseSummary(
                jdbc,
                ids.batchId(),
                UUID.fromString(setup.recipeVersionId()),
                setup.heatPhaseId(),
                "HEAT",
                1,
                duration,
                mean,
                telemetry,
                null);
        insertFinalizedPhaseSummary(
                jdbc,
                ids.batchId(),
                UUID.fromString(setup.recipeVersionId()),
                setup.holdPhaseId(),
                "HOLD",
                2,
                10.0,
                mean,
                telemetry,
                null);
        jdbc.update("UPDATE batch_run SET status = 'COMPLETED', ended_at = now() WHERE id = ?::uuid", ids.batchId());
        return ids.batchId();
    }

    private JsonNode findPhaseEnvelope(MvcResult response, String phaseCode) throws Exception {
        JsonNode phases = objectMapper
                .readTree(response.getResponse().getContentAsString())
                .get("envelopes")
                .get("phases");
        for (JsonNode phase : phases) {
            if (phaseCode.equals(phase.get("phaseCode").asText())) {
                return phase;
            }
        }
        throw new IllegalArgumentException("Phase not found: " + phaseCode);
    }
}
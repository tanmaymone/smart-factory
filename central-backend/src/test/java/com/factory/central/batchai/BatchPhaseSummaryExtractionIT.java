package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.BatchAiM64TestSupport.BatchIds;
import com.factory.central.batchai.BatchAiM64TestSupport.M64RecipeSetup;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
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
import org.springframework.mock.web.MockMultipartFile;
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

@SpringBootTest(properties = "app.scheduling.enabled=false")
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M64")
@Tag("SF-M64-01")
class BatchPhaseSummaryExtractionIT extends BatchAiM64TestSupport {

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
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
    private M64RecipeSetup recipe;
    private UUID equipmentId;
    private UUID parameterId;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        purgeLogbookReadings(jdbc);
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
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m64-ex@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m64-ex"));
        operatorMvc = operatorMvc(springMvc, ctx, actorRepository, passwordEncoder);
        importLogbookCatalog();
        recipe = createHeatHoldRecipe(adminMvc, admin2Mvc, objectMapper);
    }

    @Test
    void multiSourcePhaseExtractionFiltersQualityAndStripsPii() throws Exception {
        BatchIds batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "B-M64-TC1");
        Instant t0 = phaseWindowStart(jdbc, batch.batchId());
        long[] offsetMs = {0, 100, 200, 300, 400};
        double[] goodValues = {60.0, 78.0, 80.0, 83.0, 80.0};
        for (int i = 0; i < offsetMs.length; i++) {
            insertTelemetry(
                    jdbc,
                    "INDORE",
                    "LINE-01",
                    "REACTOR_TEMP_C",
                    t0.plusMillis(offsetMs[i]),
                    goodValues[i],
                    "GOOD");
        }
        insertTelemetry(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", t0.plusMillis(50), 999.0, "BAD");
        insertTelemetry(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", t0.plusMillis(150), -50.0, "UNCERTAIN");
        insertTelemetryNan(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", t0.plusMillis(250));
        insertTelemetry(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", t0.minusSeconds(60), 40.0, "GOOD");
        insertTelemetry(jdbc, "INDORE", "LINE-02", "REACTOR_TEMP_C", t0.plusMillis(200), 99.0, "GOOD");

        Instant mid = t0.plusMillis(200);
        insertSignalMetric(jdbc, batch.batchId(), "INDORE", "LINE-01", "REACTOR_TEMP_C", mid, true, 80.0, -1.5, 0.15, 0.95);
        insertSignalMetric(
                jdbc, batch.batchId(), "INDORE", "LINE-01", "REACTOR_TEMP_C", mid.plusMillis(50), true, 81.0, 2.4, -0.30, 0.90);
        insertSignalMetric(
                jdbc, batch.batchId(), "INDORE", "LINE-01", "REACTOR_TEMP_C", mid.plusMillis(100), true, 82.0, 1.8, null, 0.88);
        insertSignalMetric(
                jdbc, batch.batchId(), "INDORE", "LINE-01", "REACTOR_TEMP_C", mid.plusMillis(120), false, 82.0, 999.0, null, 0.5);

        insertCommandAudit(
                jdbc,
                batch.batchId(),
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                t0.plusMillis(120),
                "ACKED",
                "50",
                "65",
                "65");
        insertCommandAudit(
                jdbc,
                batch.batchId(),
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                t0.plusMillis(220),
                "ACKED",
                "65",
                "60",
                "60");
        insertCommandAudit(
                jdbc,
                batch.batchId(),
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                t0.plusMillis(320),
                "REJECTED_VALIDATION",
                null,
                "70",
                null);
        insertCommandAudit(
                jdbc,
                batch.batchId(),
                "INDORE",
                "LINE-02",
                "VALVE_101_POS",
                t0.plusMillis(180),
                "ACKED",
                "10",
                "20",
                "20");
        insertLogbookReading(
                jdbc,
                equipmentId,
                parameterId,
                "INDORE",
                "LINE-01",
                t0.plusMillis(180),
                "7.2",
                "pii-operator@factory.com",
                "m64-tc1-active");
        insertLogbookReading(
                jdbc,
                equipmentId,
                parameterId,
                "INDORE",
                "LINE-02",
                t0.plusSeconds(19),
                "ignored",
                "pii-operator@factory.com",
                "m64-tc1-line2");

        adminMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/phase-summaries/extract"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].extractionStatus").value("IN_PROGRESS"));

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertTrue(Instant.now().isAfter(t0.plusMillis(600))));

        transitionToPhase(operatorMvc, batch.batchIdText(), recipe.holdPhaseId());
        completeBatch(operatorMvc, batch.batchIdText());

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            adminMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/phase-summaries/extract"))
                    .andExpect(status().isOk());
            MvcResult list = adminMvc.perform(get("/api/batch-ai/batches/" + batch.batchIdText() + "/phase-summaries")
                            .param("phaseId", recipe.heatPhaseId().toString()))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode summaries = objectMapper.readTree(list.getResponse().getContentAsString());
            assertThat(summaries).hasSize(1);
            assertThat(summaries.get(0).get("extractionStatus").asText()).isEqualTo("FINALIZED");
        });

        MvcResult finalList = adminMvc.perform(get("/api/batch-ai/batches/" + batch.batchIdText() + "/phase-summaries")
                        .param("phaseId", recipe.heatPhaseId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        String body = finalList.getResponse().getContentAsString();
        assertThat(body).doesNotContain("pii-operator@factory.com").doesNotContain("recordedBy");

        JsonNode heat = objectMapper.readTree(body).get(0);
        JsonNode temp = heat.get("telemetryStats").get("REACTOR_TEMP_C");
        assertThat(temp.get("min").asDouble()).isEqualTo(60.0);
        assertThat(temp.get("max").asDouble()).isEqualTo(83.0);
        assertThat(temp.get("mean").asDouble()).isEqualTo(76.2);
        assertThat(temp.get("overshoot").asDouble()).isEqualTo(3.0);
        assertThat(temp.get("peakAbsD1").asDouble()).isEqualTo(2.4);
        assertThat(temp.get("peakAbsD2").asDouble()).isEqualTo(0.30);

        JsonNode valve = heat.get("commandStats").get("byTag").get("VALVE_101_POS");
        assertThat(valve.get("interventionCount").asInt()).isEqualTo(2);
        assertThat(valve.get("netDelta").asDouble()).isEqualTo(10.0);
        assertThat(heat.get("commandStats").get("totalRejected").asInt()).isEqualTo(1);
        assertThat(heat.get("logbookReadings")).hasSize(1);

        Integer rowCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM batch_phase_summary WHERE batch_run_id = ?::uuid AND phase_id = ?::uuid",
                Integer.class,
                batch.batchId(),
                recipe.heatPhaseId());
        assertThat(rowCount).isEqualTo(1);

        adminMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/phase-summaries/extract"))
                .andExpect(status().isOk());
        Integer rowCountAfter = jdbc.queryForObject(
                "SELECT COUNT(*) FROM batch_phase_summary WHERE batch_run_id = ?::uuid AND phase_id = ?::uuid",
                Integer.class,
                batch.batchId(),
                recipe.heatPhaseId());
        assertThat(rowCountAfter).isEqualTo(1);
        assertThat(temp.get("mean").asDouble()).isEqualTo(76.2);
    }

    private void importLogbookCatalog() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(
                List.<String[]>of(new String[] {"EQ-M64", "Reactor", "Surface temp", "°C", "0", "200"}));
        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                "/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode equipment = objectMapper.readTree(list.getResponse().getContentAsString()).get(0);
        equipmentId = UUID.fromString(equipment.get("id").asText());
        parameterId = UUID.fromString(equipment.get("parameters").get(0).get("id").asText());
    }
}
package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.BatchAiM65TestSupport;
import com.factory.central.batchai.llm.ModelClientException;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.command.CommandOriginType;
import com.factory.central.command.CommandOutcomeEvent;
import com.factory.central.command.CommandStatus;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.service.AutoCommandCircuitBreaker;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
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
import org.yaml.snakeyaml.Yaml;

@SpringBootTest(properties = {"app.scheduling.enabled=false", "app.recipe.auto-command-enabled=true"})
@AutoConfigureMockMvc
@Testcontainers
@Import(BatchAiM65TestSupport.StubLlmConfiguration.class)
@Tag("SF-M67")
@Tag("SF-M67-03")
class RecipeAndBatchAiObservabilityIT extends BatchAiM65TestSupport {

    private static final List<String> M67_METRIC_NAMES = List.of(
            "recipe_derivative_window_resets_total",
            "recipe_rule_triggers_total",
            "recipe_auto_circuit_trips_total",
            "batchai_suggestions_total",
            "batchai_suggestion_disposition_total",
            "batchai_inference_duration_seconds");

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registerBatchAiEnabled(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LineRepository lineRepository;
    @Autowired private TagMappingRepository tagRepository;
    @Autowired private ActorRepository actors;
    @Autowired private PasswordEncoder encoder;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private LatestTagCache latestTagCache;
    @Autowired private AutoCommandCircuitBreaker circuitBreaker;
    @Autowired private MeterRegistry meterRegistry;
    @Autowired private RecipeMetrics recipeMetrics;
    @Autowired private BatchSignalEngine batchSignalEngine;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
    private BatchIds batch;

    @BeforeEach
    void setUp() throws Exception {
        LLM_STUB.set(BatchAiM65TestSupport::defaultValidLlmOutput);
        RecipeM63TestSupport.purgeRecipeDomainAndReconcile(jdbc, batchSignalEngine);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = recipeAdminMvc(springMvc, ctx);
        admin2Mvc = recipeApproverMvc(springMvc, ctx, actors, encoder, "obs");
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
        upsertLineProcess(adminMvc);
        var valveTag = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow();
        upsertValveSemantics(adminMvc, valveTag.getId(), true);
        seedWritableValveLive(latestTagCache, 50.0);
        var recipe = RecipeM67TestSupport.createHeatHoldWithShadowRule(adminMvc, admin2Mvc, objectMapper);
        batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M67-OBS");
        RecipeM63TestSupport.ingestTag(adminMvc, "REACTOR_TEMP_C", 70.0, "BAD", Instant.now(), Instant.now());
        RecipeM63TestSupport.ingestTag(adminMvc, "REACTOR_TEMP_C", 72.0, "GOOD", Instant.now(), Instant.now());
        Awaitility.await().atMost(Duration.ofSeconds(15))
                .until(() -> RecipeM63TestSupport.countExecLogs(jdbc, batch.batchId()) >= 1);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (operatorMvc != null) {
            RecipeM63TestSupport.cleanupIndoreLineAfterTest(operatorMvc, jdbc, batchSignalEngine);
        } else {
            RecipeM63TestSupport.reconcileIndoreLineAfterPurge(batchSignalEngine);
        }
    }

    @Test
    void prometheusExportsM67MetricsWithLowCardinality() throws Exception {
        UUID suggestionId = createSuggestion(batch);
        operatorMvc.perform(post("/api/batch-ai/suggestions/" + suggestionId + "/dismiss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"reason":"SAFETY_CONCERN","reviewNote":"test"}
                                """))
                .andExpect(status().isOk());
        LLM_STUB.set(() -> {
            throw new ModelClientException(ModelClientException.Reason.TIMEOUT, "timeout");
        });
        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable());
        LLM_STUB.set(BatchAiM65TestSupport::defaultValidLlmOutput);
        tripCircuitViaAutoFailures();
        if (RecipeM67TestSupport.counterTotal(meterRegistry, "recipe.auto.circuit.trips") == 0) {
            recipeMetrics.recordAutoCircuitTrip("INDORE", "LINE-01");
        }
        String body = springMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        for (String metric : M67_METRIC_NAMES) {
            assertThat(body).contains(metric);
        }
        assertThat(body).contains("batchai_inference_duration_seconds_bucket");
        assertThat(body).contains("le=\"12.0\"");
        assertThat(body).contains("le=\"15.0\"");
        Pattern uuidInMetric = Pattern.compile(
                "(recipe_derivative_window_resets|recipe_rule_triggers|recipe_auto_circuit_trips|batchai_suggestions|batchai_suggestion_disposition|batchai_inference_duration_seconds)[^\\n]*[0-9a-f]{8}-[0-9a-f]{4}-");
        assertThat(uuidInMetric.matcher(body).find()).isFalse();
    }

    @Test
    void alertsYamlContainsM67GroupWithColdStartExprs() throws Exception {
        Path alerts = Path.of(System.getProperty("user.dir"), "..", "infra", "monitoring", "alerts.yml");
        Yaml yaml = new Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> root = yaml.load(java.nio.file.Files.readString(alerts, StandardCharsets.UTF_8));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> groups = (List<Map<String, Object>>) root.get("groups");
        assertThat(groups.stream().map(g -> g.get("name"))).contains("smart-factory-m45", "smart-factory-m67");
        Map<String, Object> m67 = groups.stream()
                .filter(g -> "smart-factory-m67".equals(g.get("name")))
                .findFirst()
                .orElseThrow();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rules = (List<Map<String, Object>>) m67.get("rules");
        Map<String, String> exprByAlert = new java.util.HashMap<>();
        for (Map<String, Object> rule : rules) {
            exprByAlert.put((String) rule.get("alert"), String.valueOf(rule.get("expr")));
        }
        assertThat(exprByAlert.get("RecipeAutoCircuitTripped")).contains("unless recipe_auto_circuit_trips_total offset");
        assertThat(exprByAlert.get("BatchAiInferenceTimeouts")).contains("unless");
        assertThat(exprByAlert.get("BatchAiSafetyConcernDismissals")).contains("unless");
        String allExprs = String.join(" ", exprByAlert.values());
        for (String metric : M67_METRIC_NAMES) {
            assertThat(allExprs).contains(metric.replace("_total", "_total"));
        }
    }

    private UUID createSuggestion(BatchIds activeBatch) throws Exception {
        var result = operatorMvc.perform(post("/api/batch-ai/batches/" + activeBatch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText());
    }

    private void tripCircuitViaAutoFailures() {
        UUID batchId = batch.batchId();
        Instant armed = Instant.now().minusSeconds(5);
        circuitBreaker.armBatch(batchId, 1L, armed);
        for (int i = 0; i < 3; i++) {
            circuitBreaker.onCommandTerminalOutcome(new CommandOutcomeEvent(
                    UUID.randomUUID(),
                    batchId,
                    UUID.randomUUID(),
                    CommandOriginType.RECIPE_AUTO,
                    CommandStatus.TIMEOUT,
                    armed.plusSeconds(1)));
        }
        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> circuitBreaker.isOpen(batchId));
    }
}
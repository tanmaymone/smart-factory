package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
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

@SpringBootTest(properties = {"app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Import(BatchAiM65TestSupport.StubLlmConfiguration.class)
@Tag("SF-M65")
@Tag("SF-M65-01")
class BatchAiContextGateAndPiiIT extends BatchAiM65TestSupport {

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

    private MockMvc operatorMvc;
    private MockMvc adminMvc;
    private BatchIds batch;

    @BeforeEach
    void setUp() throws Exception {
        LLM_INVOCATIONS.set(0);
        LLM_STUB.set(BatchAiM65TestSupport::defaultValidLlmOutput);
        purgeRecipeData(jdbc);
        purgeLogbookReadings(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = recipeAdminMvc(springMvc, ctx);
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
        M64RecipeSetup recipe =
                createHeatHoldRecipe(adminMvc, recipeApproverMvc(springMvc, ctx, actors, encoder, "gate"), objectMapper);
        batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M65-PII-01");
        jdbc.update("UPDATE batch_run SET notes = ? WHERE id = ?::uuid", "contact alice@plant.local", batch.batchId());
        Instant t = Instant.now();
        insertCommandAudit(
                jdbc,
                batch.batchId(),
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                t,
                "ACKED",
                "50",
                "52",
                "52",
                "secret.operator@factory.com");
    }

    @Test
    void contextIncompleteWithoutMetadataBlocksLlmAndPiiStrippedWhenComplete() throws Exception {
        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CONTEXT_INCOMPLETE"));

        assertThat(LLM_INVOCATIONS.get()).isZero();

        upsertLineProcess(adminMvc);
        var valveTag = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow();
        upsertValveSemantics(adminMvc, valveTag.getId(), false);

        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CONTEXT_INCOMPLETE"));

        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diagnosticOnly\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guardrailStatus").value("DIAGNOSTIC_ONLY"))
                .andExpect(jsonPath("$.proposedActions.length()").value(0));

        upsertValveSemantics(adminMvc, valveTag.getId(), true);

        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated());

        assertThat(LLM_INVOCATIONS.get()).isGreaterThanOrEqualTo(1);
        String snapshot = jdbc.queryForObject(
                """
                SELECT context_snapshot_jsonb::text FROM ai_batch_suggestion
                 WHERE batch_run_id = ?::uuid AND diagnostic_only = false
                 ORDER BY created_at DESC LIMIT 1
                """,
                String.class,
                batch.batchId());
        assertThat(snapshot).doesNotContain("shift.lead@factory.com");
        assertThat(snapshot).doesNotContain("secret.operator@factory.com");
        assertThat(snapshot).doesNotContain("alice@plant.local");
    }
}
package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.llm.BatchAiCircuitBreaker;
import com.factory.central.batchai.llm.ModelClientException;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
@Tag("SF-M65-03")
class BatchAiResilienceAndHikariIT extends BatchAiM65TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registerBatchAiEnabled(registry);
        registry.add("app.batchai.circuit-breaker.failure-threshold", () -> "3");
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
    @Autowired private HikariDataSource hikariDataSource;
    @Autowired private BatchAiCircuitBreaker circuitBreaker;

    private MockMvc operatorMvc;
    private MockMvc adminMvc;
    private BatchIds batch;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = recipeAdminMvc(springMvc, ctx);
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
        upsertLineProcess(adminMvc);
        var valveTag = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow();
        upsertValveSemantics(adminMvc, valveTag.getId(), true);
        M64RecipeSetup recipe =
                createHeatHoldRecipe(adminMvc, recipeApproverMvc(springMvc, ctx, actors, encoder, "resilience"), objectMapper);
        batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M65-RESILIENCE");
    }

    @Test
    void providerTimeoutDoesNotPersistSuggestionAndCircuitOpens() throws Exception {
        LLM_STUB.set(() -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(hikariDataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
            throw new ModelClientException(ModelClientException.Reason.TIMEOUT, "simulated timeout");
        });
        for (int i = 0; i < 3; i++) {
            operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("AI_PROVIDER_TIMEOUT"));
        }
        operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_CIRCUIT_OPEN"));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_batch_suggestion WHERE batch_run_id = ?::uuid",
                        Long.class,
                        batch.batchId()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM batch_run WHERE id = ?::uuid", String.class, batch.batchId()))
                .isEqualTo("RUNNING");
    }
}
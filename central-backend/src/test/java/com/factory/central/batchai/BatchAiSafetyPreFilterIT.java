package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ProposedAction;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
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
@Tag("SF-M65-02")
class BatchAiSafetyPreFilterIT extends BatchAiM65TestSupport {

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

    private MockMvc operatorMvc;
    private MockMvc adminMvc;
    private BatchIds batch;
    private UUID suggestionId;

    @BeforeEach
    void setUp() throws Exception {
        LLM_STUB.set(() -> new com.factory.central.batchai.llm.BatchSuggestionModelClient.ModelSuggestionOutput(
                null,
                null,
                List.of(),
                List.of(),
                llmJson(
                        "Mixed actions",
                        List.of(
                                new ProposedAction("VALVE_101_POS", 55.0, "ok", "heat"),
                                new ProposedAction("HALLUCINATED_TAG", 1.0, "bad tag", "none"),
                                new ProposedAction("VALVE_101_POS", 250.0, "oob", "heat")),
                        List.of())));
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
        seedWritableValveLive(latestTagCache, 50.0);
        M64RecipeSetup recipe =
                createHeatHoldRecipe(adminMvc, recipeApproverMvc(springMvc, ctx, actors, encoder, "prefilter"), objectMapper);
        batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M65-PREFILTER");
        var result = operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guardrailStatus").value("PARTIAL_BLOCKED"))
                .andReturn();
        suggestionId =
                UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    void unsafeActionsBlockedAndCommandRejectsGuardrailedIndex() throws Exception {
        String actionsJson = jdbc.queryForObject(
                "SELECT proposed_actions_jsonb::text FROM ai_batch_suggestion WHERE id = ?::uuid",
                String.class,
                suggestionId);
        assertThat(actionsJson).contains("BLOCKED_BY_GUARDRAIL");
        assertThat(actionsJson).contains("TAG_NOT_IN_PHASE_ALLOWED_MANIPULATED");

        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"VALVE_101_POS",
                                  "targetValue":250.0,"reason":"ai blocked",
                                  "aiSuggestionId":"%s","aiSuggestionActionIndex":2
                                }
                                """
                                        .formatted(suggestionId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("AI_SUGGESTION_GUARDRAIL_BLOCKED"));

        long auditCount = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class);
        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"VALVE_101_POS",
                                  "targetValue":55.0,"reason":"ai ok",
                                  "aiSuggestionId":"%s","aiSuggestionActionIndex":0
                                }
                                """
                                        .formatted(suggestionId)))
                .andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class))
                .isEqualTo(auditCount + 1);
    }
}
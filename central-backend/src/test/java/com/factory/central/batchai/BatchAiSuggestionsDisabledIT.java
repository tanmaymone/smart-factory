package com.factory.central.batchai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.batchai.llm.BatchSuggestionModelClient;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        properties = {
            "app.scheduling.enabled=false",
            "app.batchai.enabled=false"
        })
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M65")
@Tag("SF-M65-03")
class BatchAiSuggestionsDisabledIT extends BatchAiM65TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LineRepository lineRepository;
    @Autowired private ActorRepository actors;
    @Autowired private PasswordEncoder encoder;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired(required = false)
    private BatchSuggestionModelClient liveModelClient;

    private MockMvc operatorMvc;
    private MockMvc adminMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = recipeAdminMvc(springMvc, ctx);
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
        upsertLineProcess(adminMvc);
        M64RecipeSetup recipe =
                createHeatHoldRecipe(adminMvc, recipeApproverMvc(springMvc, ctx, actors, encoder, "disabled"), objectMapper);
        startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M65-DISABLED");
    }

    @Test
    void generateRejectedWhenFeatureDisabledByDefault() throws Exception {
        org.assertj.core.api.Assertions.assertThat(liveModelClient).isNull();
        String batchId = jdbc.queryForObject(
                "SELECT id::text FROM batch_run ORDER BY created_at DESC LIMIT 1", String.class);
        operatorMvc.perform(post("/api/batch-ai/batches/" + batchId + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_SUGGESTIONS_DISABLED"));
    }
}
package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.CentralBackendApplication;
import com.factory.central.access.ActorRepository;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.modulith.core.ApplicationModules;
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
@Tag("SF-M65-04")
class BatchAiProvenanceAndDispositionIT extends BatchAiM65TestSupport {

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
    private MockMvc viewerMvc;
    private MockMvc adminMvc;
    private UUID valveTagId;

    @BeforeEach
    void setUp() throws Exception {
        LLM_STUB.set(BatchAiM65TestSupport::defaultValidLlmOutput);
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = recipeAdminMvc(springMvc, ctx);
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
        viewerMvc = viewerMvc(springMvc, ctx, actors, encoder);
        upsertLineProcess(adminMvc);
        seedWritableValveLive(latestTagCache, 50.0);
        valveTagId = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow()
                .getId();
        upsertValveSemantics(adminMvc, valveTagId, true);
    }

    @Test
    void advisoryProvenanceCasDismissAndModulith() throws Exception {
        ApplicationModules.of(CentralBackendApplication.class).verify();

        M64RecipeSetup recipe =
                createHeatHoldRecipe(adminMvc, recipeApproverMvc(springMvc, ctx, actors, encoder, "prov"), objectMapper);
        BatchIds batch = startRunningBatch(operatorMvc, objectMapper, recipe.recipeVersionId(), "M65-PROV");

        viewerMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        var created = operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.evidenceCited").isArray())
                .andReturn();
        UUID suggestionId = UUID.fromString(
                objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        viewerMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                        "/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions"))
                .andExpect(status().isOk());

        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagId":"%s",
                                  "targetValue":57.5,"requestedBy":"spoofed@evil.local",
                                  "reason":"ai-assisted write",
                                  "aiSuggestionId":"%s","aiSuggestionActionIndex":0
                                }
                                """
                                        .formatted(valveTagId, suggestionId)))
                .andExpect(status().isAccepted());

        String status = jdbc.queryForObject(
                "SELECT status FROM ai_batch_suggestion WHERE id = ?::uuid", String.class, suggestionId);
        assertThat(status).isEqualTo("MODIFIED_ACCEPTED");

        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM ai_batch_suggestion WHERE id = ?::uuid", UUID.class, suggestionId);
        assertThat(jdbc.queryForObject(
                        "SELECT origin_type FROM command_audit_logs WHERE command_id = ?",
                        String.class,
                        commandId))
                .isEqualTo("AI_ASSISTED");
        assertThat(jdbc.queryForObject(
                        "SELECT ai_suggestion_id FROM command_audit_logs WHERE command_id = ?",
                        UUID.class,
                        commandId))
                .isEqualTo(suggestionId);
        String requestedBy = jdbc.queryForObject(
                "SELECT requested_by FROM command_audit_logs WHERE command_id = ?", String.class, commandId);
        assertThat(requestedBy).isEqualTo("operator-m64@factory.com");
        assertThat(requestedBy).isNotEqualTo("spoofed@evil.local");

        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"VALVE_101_POS",
                                  "targetValue":57.5,"reason":"dup",
                                  "aiSuggestionId":"%s","aiSuggestionActionIndex":0
                                }
                                """
                                        .formatted(suggestionId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AI_SUGGESTION_NOT_PENDING"));

        UUID suggestion2 = createPendingSuggestion(batch);
        operatorMvc.perform(post("/api/batch-ai/suggestions/" + suggestion2 + "/dismiss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"SAFETY_CONCERN\",\"reviewNote\":\"vibration\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.dismissalReason").value("SAFETY_CONCERN"));

        assertThatThrownBy(() ->
                        jdbc.update(
                                "UPDATE command_audit_logs SET ai_suggestion_id = ? WHERE command_id = ?",
                                UUID.randomUUID(),
                                commandId))
                .hasMessageContaining("immutable");
    }

    private UUID createPendingSuggestion(BatchIds batch) throws Exception {
        var created = operatorMvc.perform(post("/api/batch-ai/batches/" + batch.batchIdText() + "/suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(
                objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());
    }
}
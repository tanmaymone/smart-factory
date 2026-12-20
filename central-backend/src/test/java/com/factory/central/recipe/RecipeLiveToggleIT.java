package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M6R")
class RecipeLiveToggleIT extends RecipeM61TestSupport {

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
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LineSignalEngine lineSignalEngine;

    private MockMvc supervisorMvc;
    private MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        supervisorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-live@factory.com", ActorRole.SUPERVISOR, "sup-live"));
        admin2Mvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "adm-live@factory.com", ActorRole.ONBOARDING_ADMIN, "adm-live"));
        AuthTestSupport.adminSession(springMvc);
    }

    @Test
    void liveRequiresApprovedVersion() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIVE-REQ");
        supervisorMvc.perform(put("/api/recipes/" + recipe.get("id").asText() + "/live")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"live\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECIPE_NOT_APPROVED"));
    }

    @Test
    void draftCannotGoLive() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIVE-DRAFT");
        RecipeM6RSupport.saveDraft(supervisorMvc, RecipeM6RSupport.firstVersionId(recipe));
        supervisorMvc.perform(put("/api/recipes/" + recipe.get("id").asText() + "/live")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"live\":true}"))
                .andExpect(status().isConflict());
    }

    @Test
    void multipleLiveRecipesOnOneLineAllowed() throws Exception {
        String a = approveNamed("LIVE-A");
        String b = approveNamed("LIVE-B");
        RecipeM6RSupport.setLive(supervisorMvc, a, true);
        RecipeM6RSupport.setLive(supervisorMvc, b, true);
        supervisorMvc.perform(get("/api/recipes/" + a)).andExpect(jsonPath("$.live").value(true));
        supervisorMvc.perform(get("/api/recipes/" + b)).andExpect(jsonPath("$.live").value(true));
    }

    @Test
    void notLiveStopsTracking() throws Exception {
        String id = approveNamed("LIVE-OFF");
        RecipeM6RSupport.setLive(supervisorMvc, id, true);
        RecipeM6RSupport.setLive(supervisorMvc, id, false);
        assertThat(lineSignalEngine.context("INDORE", "LINE-01")).isNull();
    }

    @Test
    void archiveForcesNotLive() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIVE-ARCH");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipe.get("id").asText(), true);
        supervisorMvc.perform(post("/api/recipes/versions/" + versionId + "/archive")).andExpect(status().isOk());
        supervisorMvc.perform(get("/api/recipes/" + recipe.get("id").asText()))
                .andExpect(jsonPath("$.live").value(false));
    }

    @Test
    void approveWhileLiveForcesVersionSuperseded() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIVE-SUP");
        String recipeId = recipe.get("id").asText();
        String v1 = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, v1);
        RecipeM6RSupport.approve(admin2Mvc, v1);
        RecipeM6RSupport.setLive(supervisorMvc, recipeId, true);
        MvcResult cloned = supervisorMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cloneFromVersionId\":\"" + v1 + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String v2 = objectMapper.readTree(cloned.getResponse().getContentAsString()).get("id").asText();
        RecipeM6RSupport.approve(admin2Mvc, v2);
        supervisorMvc.perform(get("/api/recipes/" + recipeId))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.notLiveReason").value("VERSION_SUPERSEDED"));
    }

    @Test
    void liveRejectsNonNumericTags() throws Exception {
        jdbc.update(
                """
                INSERT INTO tag_mappings (
                    id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
                    data_type, unit, writable, deadband, lifecycle)
                VALUES (gen_random_uuid(), 'INDORE', 'LINE-01', 'BOOL_LIVE', 'flag', 'OPC_UA',
                    'opc.tcp://localhost', 'nsu=http://example;i=3', 'BOOLEAN', '', false, 0, 'ACTIVE')
                ON CONFLICT (site_id, line_id, tag_code) DO NOTHING
                """);
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIVE-BOOL");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"BOOL_LIVE","operator":"GT","threshold":0},
                                 "action":{"targetTagCode":"VALVE_101_POS","targetValue":35.0}}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void outOfOrderReconcileKeepsNewerEpoch() throws Exception {
        String id = approveNamed("LIVE-EPOCH");
        RecipeM6RSupport.setLive(supervisorMvc, id, true);
        RecipeM6RSupport.setLive(supervisorMvc, id, false);
        RecipeM6RSupport.setLive(supervisorMvc, id, true);
        lineSignalEngine.reconcileLine("INDORE", "LINE-01");
        lineSignalEngine.reconcileLine("INDORE", "LINE-01");
        Long epoch = jdbc.queryForObject("SELECT live_epoch FROM recipe WHERE id = ?::uuid", Long.class, id);
        assertThat(epoch).isEqualTo(2L);
        assertThat(lineSignalEngine.context("INDORE", "LINE-01")).isNotNull();
        assertThat(lineSignalEngine.context("INDORE", "LINE-01").liveRecipes().values().iterator().next().liveEpoch())
                .isEqualTo(2L);
    }

    private String approveNamed(String code) throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, code);
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        return recipe.get("id").asText();
    }
}

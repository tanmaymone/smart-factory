package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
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
class RecipeLifecycleApiIT extends RecipeM61TestSupport {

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

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc supervisorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        Cookie admin2 = seedAndLogin(
                springMvc, ctx, actorRepository, passwordEncoder, "admin2-m6r@factory.com", ActorRole.ONBOARDING_ADMIN, "admin2-m6r");
        admin2Mvc = mvc(ctx, admin2);
        Cookie supervisor = seedAndLogin(
                springMvc, ctx, actorRepository, passwordEncoder, "sup-m6r@factory.com", ActorRole.SUPERVISOR, "sup-m6r");
        supervisorMvc = mvc(ctx, supervisor);
    }

    @Test
    void createBlankDraftHasNullConditionAndAction() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-BLANK");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        adminMvc.perform(get("/api/recipes/versions/" + versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.action").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void draftUpdatePersistsConditionAndAction() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-UPD");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        adminMvc.perform(get("/api/recipes/versions/" + versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition.tagCode").value("REACTOR_TEMP_C"))
                .andExpect(jsonPath("$.action.targetTagCode").value("VALVE_101_POS"));
    }

    @Test
    void approveIncompleteDraftIs422() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-INC");
        admin2Mvc.perform(post("/api/recipes/versions/" + RecipeM6RSupport.firstVersionId(recipe) + "/approve"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CONDITION_AST"));
    }

    @Test
    void approveDraftSucceeds() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-APR");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.configHash").isString());
    }

    @Test
    void selfApprovalIsForbidden() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(adminMvc, objectMapper, "LIFE-SELF");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(adminMvc, versionId);
        adminMvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));
    }

    @Test
    void approvedVersionIsImmutable() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-IMM");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        supervisorMvc.perform(put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"condition\":" + RecipeM6RSupport.CONDITION + ",\"action\":" + RecipeM6RSupport.ACTION + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECIPE_VERSION_NOT_DRAFT"));
    }

    @Test
    void cloneCreatesNewDraft() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-CLONE");
        String recipeId = recipe.get("id").asText();
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        supervisorMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cloneFromVersionId\":\"" + versionId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.action.targetValue").value(35.0));
    }

    @Test
    void approveV2ArchivesPriorApproved() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-V2");
        String recipeId = recipe.get("id").asText();
        String v1 = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, v1);
        RecipeM6RSupport.approve(admin2Mvc, v1);
        MvcResult cloned = supervisorMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cloneFromVersionId\":\"" + v1 + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String v2 = objectMapper.readTree(cloned.getResponse().getContentAsString()).get("id").asText();
        RecipeM6RSupport.approve(admin2Mvc, v2);
        adminMvc.perform(get("/api/recipes/versions/" + v1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        adminMvc.perform(get("/api/recipes/versions/" + v2))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void archiveLiveVersionForcesNotLive() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-ARCH");
        String recipeId = recipe.get("id").asText();
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipeId, true);
        supervisorMvc.perform(post("/api/recipes/versions/" + versionId + "/archive"))
                .andExpect(status().isOk());
        adminMvc.perform(get("/api/recipes/" + recipeId))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.notLiveReason").value("VERSION_ARCHIVED"));
    }

    @Test
    void listIsScopedToSiteAndLine() throws Exception {
        RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-LIST");
        adminMvc.perform(get("/api/recipes").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("LIFE-LIST"));
        adminMvc.perform(get("/api/recipes").param("siteId", "INDORE").param("lineId", "LINE-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void booleanTagRejectedOnSave() throws Exception {
        jdbc.update(
                """
                INSERT INTO tag_mappings (
                    id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
                    data_type, unit, writable, deadband, lifecycle)
                VALUES (gen_random_uuid(), 'INDORE', 'LINE-01', 'BOOL_FLAG', 'flag', 'OPC_UA',
                    'opc.tcp://localhost', 'nsu=http://example;i=1', 'BOOLEAN', '', false, 0, 'ACTIVE')
                ON CONFLICT (site_id, line_id, tag_code) DO NOTHING
                """);
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-BOOL");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"BOOL_FLAG","operator":"GT","threshold":0},
                                 "action":{"targetTagCode":"VALVE_101_POS","targetValue":35.0}}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CONDITION_AST"));
    }

    @Test
    void stringTargetRejectedOnSave() throws Exception {
        jdbc.update(
                """
                INSERT INTO tag_mappings (
                    id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
                    data_type, unit, writable, deadband, lifecycle)
                VALUES (gen_random_uuid(), 'INDORE', 'LINE-01', 'STR_TAG', 'str', 'OPC_UA',
                    'opc.tcp://localhost', 'nsu=http://example;i=2', 'STRING', '', true, 0, 'ACTIVE')
                ON CONFLICT (site_id, line_id, tag_code) DO NOTHING
                """);
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "LIFE-STR");
        supervisorMvc.perform(put("/api/recipes/versions/" + RecipeM6RSupport.firstVersionId(recipe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":%s,"action":{"targetTagCode":"STR_TAG","targetValue":1.0}}
                                """
                                        .formatted(RecipeM6RSupport.CONDITION)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_ACTION"));
    }
}

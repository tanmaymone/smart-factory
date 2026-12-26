package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M6R")
class RecipeRbacIT extends RecipeM61TestSupport {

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

    private MockMvc viewerMvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;
    private MockMvc adminMvc;
    private MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        viewerMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "view-m6r@factory.com", ActorRole.VIEWER, "view-m6r"));
        operatorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "op-m6r@factory.com", ActorRole.OPERATOR, "op-m6r"));
        supervisorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-rbac@factory.com", ActorRole.SUPERVISOR, "sup-rbac"));
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "admin-rbac@factory.com", ActorRole.ONBOARDING_ADMIN, "admin-rbac"));
    }

    @Test
    void viewerCanRead() throws Exception {
        RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "RBAC-READ");
        viewerMvc.perform(get("/api/recipes").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    @Test
    void operatorCannotWriteApproveOrLive() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "RBAC-OP");
        String recipeId = recipe.get("id").asText();
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        operatorMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\",\"code\":\"RBAC-OP2\",\"name\":\"x\"}"))
                .andExpect(status().isForbidden());
        operatorMvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isForbidden());
        operatorMvc.perform(put("/api/recipes/" + recipeId + "/live")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"live\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void supervisorCanWriteAndToggleLive() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "RBAC-SUP");
        String recipeId = recipe.get("id").asText();
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        supervisorMvc.perform(put("/api/recipes/" + recipeId + "/live")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"live\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanApprove() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "RBAC-ADM");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isOk());
        supervisorMvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isForbidden());
    }
}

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
@Tag("SF-M61")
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

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        Cookie admin2 = seedAndLogin(
                springMvc, ctx, actorRepository, passwordEncoder, "admin2-m61@factory.com", ActorRole.ONBOARDING_ADMIN, "admin2-m61");
        admin2Mvc = mvc(ctx, admin2);
    }

    @Test
    void sfM6102VersionApprovalImmutabilityAndSelfApprovalDenial() throws Exception {
        MvcResult recipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M61-RCP","name":"M61 Recipe"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = objectMapper.readTree(recipe.getResponse().getContentAsString()).get("id").asText();

        MvcResult version = adminMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId =
                objectMapper.readTree(version.getResponse().getContentAsString()).get("id").asText();

        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECIPE_VERSION_NO_PHASES"));

        adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"P1","name":"Heat",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":40.0}],
                                  "allowedManipulatedTags":["REACTOR_TEMP_SP"]
                                }
                                """))
                .andExpect(status().isCreated());

        adminMvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));

        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("admin2-m61@factory.com"))
                .andExpect(jsonPath("$.configHash").isString());

        adminMvc.perform(put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cqa\":[],\"failureModes\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECIPE_VERSION_IMMUTABLE"));

        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/archive"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }
}
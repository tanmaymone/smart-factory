package com.factory.central.recipe;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
@Tag("SF-M68")
class RecipeDemoSeedIT extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.demo-seed-enabled", () -> "true");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc adminMvc;
    private MockMvc operatorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        jdbc.update(
                """
                UPDATE tag_mappings SET writable = CASE
                  WHEN tag_code IN ('VALVE_101_POS', 'REACTOR_TEMP_SP') THEN true
                  ELSE writable
                END
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01'
                """);
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        Cookie op =
                seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "op-m68@factory.com", ActorRole.OPERATOR, "op-m68");
        operatorMvc = mvc(ctx, op);
    }

    @Test
    void sfM6802OperatorForbiddenEvenWhenEnabled() throws Exception {
        operatorMvc.perform(post("/api/recipes/demo/seed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void sfM6803SeedCreatesCommissioningPresetAndIdempotent() throws Exception {
        MvcResult first = adminMvc.perform(post("/api/recipes/demo/seed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seeded").value(true))
                .andExpect(jsonPath("$.ruleIds", hasSize(3)))
                .andReturn();
        JsonNode body = objectMapper.readTree(first.getResponse().getContentAsString());
        String recipeId = body.get("recipeId").asText();
        String versionId = body.get("versionId").asText();

        Integer autoRules = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe_rule WHERE recipe_version_id = ?::uuid AND execution_mode = 'AUTO_COMMAND'",
                Integer.class,
                versionId);
        org.junit.jupiter.api.Assertions.assertEquals(0, autoRules);

        Long policy = jdbc.queryForObject(
                "SELECT COUNT(*) FROM line_automation_policy WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND auto_command_enabled = true",
                Long.class);
        org.junit.jupiter.api.Assertions.assertEquals(0L, policy);

        JsonNode proposeRule = null;
        var rules = adminMvc.perform(get("/api/recipes/versions/" + versionId + "/rules"))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode rule : objectMapper.readTree(rules.getResponse().getContentAsString())) {
            if ("commission-propose".equals(rule.get("ruleKey").asText())) {
                proposeRule = rule;
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertNotNull(proposeRule);
        org.junit.jupiter.api.Assertions.assertEquals(
                "DELTA_FROM_SETPOINT", proposeRule.get("condition").get("conditions").get(0).get("metric").asText());

        adminMvc.perform(post("/api/recipes/demo/seed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seeded").value(false))
                .andExpect(jsonPath("$.recipeId").value(recipeId));

        Integer recipeCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recipe WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND code = 'COMMISSIONING'",
                Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(1, recipeCount);
    }

    @Test
    void sfM6804InsufficientTagsWhenNoWritableMv() throws Exception {
        jdbc.update(
                "UPDATE tag_mappings SET writable = false WHERE site_id = 'INDORE' AND line_id = 'LINE-01'");
        adminMvc.perform(post("/api/recipes/demo/seed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECIPE_DEMO_SEED_INSUFFICIENT_TAGS"));
        Integer recipes = jdbc.queryForObject("SELECT COUNT(*) FROM recipe WHERE code = 'COMMISSIONING'", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(0, recipes);
    }
}
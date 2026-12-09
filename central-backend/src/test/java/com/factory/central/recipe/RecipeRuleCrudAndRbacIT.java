package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
@Tag("SF-M63")
class RecipeRuleCrudAndRbacIT extends RecipeM61TestSupport {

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

    private MockMvc supervisorMvc;
    private MockMvc viewerMvc;
    private String versionId;
    private String phaseId;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        Cookie supervisor = seedAndLogin(
                springMvc,
                ctx,
                actorRepository,
                passwordEncoder,
                "supervisor-m63@factory.com",
                ActorRole.SUPERVISOR,
                "supervisor-m63");
        supervisorMvc = mvc(ctx, supervisor);
        Cookie viewer = seedAndLogin(
                springMvc,
                ctx,
                actorRepository,
                passwordEncoder,
                "viewer-m63@factory.com",
                ActorRole.VIEWER,
                "viewer-m63");
        viewerMvc = mvc(ctx, viewer);

        MvcResult recipe = supervisorMvc
                .perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M63-RULE-CRUD","name":"M63 Rule CRUD"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = objectMapper.readTree(recipe.getResponse().getContentAsString()).get("id").asText();

        MvcResult version = supervisorMvc
                .perform(post("/api/recipes/" + recipeId + "/versions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        versionId = objectMapper.readTree(version.getResponse().getContentAsString()).get("id").asText();

        MvcResult phase = supervisorMvc
                .perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"HEAT","name":"Heat",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":40.0}],
                                  "allowedManipulatedTags":["REACTOR_TEMP_SP"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        phaseId = objectMapper.readTree(phase.getResponse().getContentAsString()).get("id").asText();
    }

    @Test
    void supervisorCanCreateRuleViewerCanList() throws Exception {
        String body =
                """
                {
                  "phaseId": "%s",
                  "ruleKey": "shadow-d1",
                  "name": "Shadow D1",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 50.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """
                        .formatted(phaseId);
        supervisorMvc
                .perform(post("/api/recipes/versions/{versionId}/rules", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ruleKey").value("shadow-d1"));

        viewerMvc
                .perform(get("/api/recipes/versions/{versionId}/rules", versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ruleKey").value("shadow-d1"));
    }

    @Test
    void viewerCannotCreateRule() throws Exception {
        String body =
                """
                {
                  "ruleKey": "denied",
                  "name": "Denied",
                  "priority": 1,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 1.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
        viewerMvc
                .perform(post("/api/recipes/versions/{versionId}/rules", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @Tag("SF-M69")
    void supervisorCanDeleteRuleFromDraftViewerCannot() throws Exception {
        String body =
                """
                {
                  "phaseId": "%s",
                  "ruleKey": "to-delete",
                  "name": "Delete me",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 50.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """
                        .formatted(phaseId);
        MvcResult created = supervisorMvc
                .perform(post("/api/recipes/versions/{versionId}/rules", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        String ruleId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        viewerMvc
                .perform(delete("/api/recipes/versions/{versionId}/rules/{ruleId}", versionId, ruleId))
                .andExpect(status().isForbidden());

        supervisorMvc
                .perform(delete("/api/recipes/versions/{versionId}/rules/{ruleId}", versionId, ruleId))
                .andExpect(status().isNoContent());

        supervisorMvc
                .perform(get("/api/recipes/versions/{versionId}/rules", versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }
}
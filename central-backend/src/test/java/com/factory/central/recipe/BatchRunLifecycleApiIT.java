package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.ActorRepository;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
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
class BatchRunLifecycleApiIT extends RecipeM61TestSupport {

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
    @Autowired private SiteRepository siteRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
    private String versionId;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        siteRepository.findById("INDORE").ifPresent(site -> {
            site.apply(
                    site.getName(),
                    site.getTimezone(),
                    RegistryLifecycle.ACTIVE,
                    site.getSiteLabel(),
                    site.getLineLabel());
            siteRepository.save(site);
        });
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m61@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m61"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m61@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m61"));
        versionId = createApprovedVersion();
    }

    @Test
    void sfM6103BatchStartActiveUniquenessAndLifecycle() throws Exception {
        operatorMvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","recipeVersionId":"%s",
                                  "batchCode":"B-M61-1","startImmediately":true
                                }
                                """
                                        .formatted(versionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.autoCommandEnabled").value(false))
                .andExpect(jsonPath("$.startedBy").value("operator-m61@factory.com"));

        operatorMvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","recipeVersionId":"%s",
                                  "batchCode":"B-M61-2","startImmediately":true
                                }
                                """
                                        .formatted(versionId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_BATCH_ALREADY_EXISTS"));
    }

    private String createApprovedVersion() throws Exception {
        MvcResult recipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M61-BATCH","name":"Batch Recipe"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = objectMapper.readTree(recipe.getResponse().getContentAsString()).get("id").asText();
        MvcResult version = adminMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        String vid = objectMapper.readTree(version.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/recipes/versions/" + vid + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"P1","name":"Run",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":40.0}],
                                  "allowedManipulatedTags":["REACTOR_TEMP_SP"]
                                }
                                """))
                .andExpect(status().isCreated());
        admin2Mvc.perform(post("/api/recipes/versions/" + vid + "/approve")).andExpect(status().isOk());
        return vid;
    }
}
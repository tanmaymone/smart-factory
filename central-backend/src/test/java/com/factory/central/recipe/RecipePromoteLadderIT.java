package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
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
@Tag("SF-M69")
class RecipePromoteLadderIT extends RecipeM63TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired MockMvc springMvc;
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;
    @Autowired EdgeHealthCache edgeHealthCache;
    @Autowired ActorRepository actorRepository;
    @Autowired PasswordEncoder passwordEncoder;

    MockMvc adminMvc;
    MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m69prom@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m69prom"));
    }

    @Test
    void sfM69PromoteProofGateAndPriorApprovedFlag() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String ruleId = addRule(adminMvc, recipe.versionId(), recipe.phaseId(), shadowProposeBody("shadow-promote"));
        approveVersion(admin2Mvc, recipe.versionId());

        adminMvc.perform(
                        post("/api/recipes/versions/" + recipe.versionId() + "/rules/" + ruleId + "/promote")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(promoteBody(true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROOF_STEP_REQUIRED"));

        adminMvc.perform(
                        post("/api/recipes/versions/" + recipe.versionId() + "/rules/" + ruleId + "/promote")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(promoteBody(false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROOF_STEP_REQUIRED"));

        adminMvc.perform(get("/api/recipes/versions/" + recipe.versionId() + "/rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].priorApprovedWriteAvailable").value(false));
    }

    private static String promoteBody(boolean usePrior) {
        return """
                {
                  "backtestBatchRunId":null,
                  "usePriorApprovedWrites":%s,
                  "maxDeltaPerCommand":2.0,
                  "maxAutoCommandsPerHour":5,
                  "maxAutoCommandsPerBatch":5,
                  "cooldownSeconds":60
                }
                """
                .formatted(usePrior);
    }

    private static String shadowProposeBody(String ruleKey) {
        return """
                {
                  "phaseId":"__PHASE_ID__","ruleKey":"%s","name":"N","priority":1,
                  "executionMode":"PROPOSE_COMMAND",
                  "condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"REACTOR_TEMP_C","operator":"GT","threshold":80},
                  "action":{"targetTagCode":"REACTOR_TEMP_SP","calculationMode":"ABSOLUTE","value":45,"proposalTtlSeconds":300,"reasonTemplate":"r"},
                  "dwellSeconds":0,"cooldownSeconds":0,"ownerActorId":"admin@factory.com","enabled":true
                }
                """
                .formatted(ruleKey);
    }
}
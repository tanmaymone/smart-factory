package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.recipe.signal.BatchSignalEngine;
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
@Tag("SF-M69")
class RecipeAutomationReadinessIT extends RecipeM63TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.auto-command-enabled", () -> "true");
    }

    @Autowired MockMvc springMvc;
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;
    @Autowired EdgeHealthCache edgeHealthCache;
    @Autowired BatchSignalEngine batchSignalEngine;
    @Autowired ActorRepository actorRepository;
    @Autowired PasswordEncoder passwordEncoder;

    MockMvc adminMvc;
    MockMvc admin2Mvc;
    MockMvc operatorMvc;
    MockMvc supervisorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeDomainAndReconcile(jdbc, batchSignalEngine);
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m69ready@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m69ready"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m69ready@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m69ready"));
        supervisorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "supervisor-m69ready@factory.com",
                        ActorRole.SUPERVISOR,
                        "supervisor-m69ready"));
    }

    @Test
    void sfM69AutomationReadinessBlockers() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                """
                {
                  "phaseId":"__PHASE_ID__","ruleKey":"prop","name":"P","priority":1,
                  "executionMode":"PROPOSE_COMMAND",
                  "condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"REACTOR_TEMP_C","operator":"GT","threshold":80},
                  "action":{"targetTagCode":"REACTOR_TEMP_SP","calculationMode":"ABSOLUTE","value":45,"proposalTtlSeconds":300,"reasonTemplate":"r"},
                  "dwellSeconds":0,"cooldownSeconds":0,"ownerActorId":"admin@factory.com","enabled":true
                }
                """);
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId = startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M69-READY");

        JsonNode readiness =
                objectMapper.readTree(operatorMvc.perform(get("/api/batches/" + batchId + "/automation-readiness"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
        assertThat(readiness.get("ready").asBoolean()).isFalse();

        supervisorMvc.perform(put("/api/recipes/automation-policy/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":false}"))
                .andExpect(status().isOk());
        readiness = objectMapper.readTree(operatorMvc.perform(get("/api/batches/" + batchId + "/automation-readiness"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        assertThat(readiness.get("blockers").toString()).contains("LINE_DISABLED");

        Boolean batchFlagBefore = jdbc.queryForObject(
                "SELECT auto_command_enabled FROM batch_run WHERE id::text = ?", Boolean.class, batchId);
        operatorMvc.perform(get("/api/batches/" + batchId + "/automation-readiness")).andExpect(status().isOk());
        Boolean batchFlagAfter = jdbc.queryForObject(
                "SELECT auto_command_enabled FROM batch_run WHERE id::text = ?", Boolean.class, batchId);
        assertThat(batchFlagAfter).isEqualTo(batchFlagBefore);
    }
}
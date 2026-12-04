package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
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

@SpringBootTest(properties = {"app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M67")
@Tag("SF-M67-02")
class RecipeBacktestGuardrailsIT extends RecipeM67TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.backtest.max-samples", () -> "10");
        registry.add("app.recipe.backtest.max-window-days", () -> "7");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private SiteRepository siteRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private LatestTagCache latestTagCache;
    @Autowired private MeterRegistry meterRegistry;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;
    private CompletedBatchSeed seed;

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
        activateLine(lineRepository, "PUNE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m67@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m67"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m67@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m67"));
        supervisorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "supervisor-m67@factory.com",
                        ActorRole.SUPERVISOR,
                        "supervisor-m67"));
        Instant t0 = Instant.now().minusSeconds(600);
        seed = seedCompletedBatchWithRamp(adminMvc, admin2Mvc, operatorMvc, objectMapper, t0);
    }

    @Test
    void rbacAndParameterValidation() throws Exception {
        String draftV2 = createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = addPhaseP1(adminMvc, draftV2, objectMapper);
        addRule(adminMvc, draftV2, phaseId, shadowRuleBody());
        String path = backtestPath(draftV2, seed.batchRunId());

        springMvc.perform(post(path)).andExpect(status().isUnauthorized());
        operatorMvc.perform(post(path)).andExpect(status().isForbidden());
        supervisorMvc.perform(post(path)).andExpect(status().isOk());
        adminMvc.perform(post(path)).andExpect(status().isOk());

        adminMvc.perform(post("/api/recipes/versions/" + draftV2 + "/backtest"))
                .andExpect(status().isBadRequest());

        UUID missingVersion = UUID.randomUUID();
        adminMvc.perform(post(backtestPath(missingVersion.toString(), seed.batchRunId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECIPE_VERSION_NOT_FOUND"));

        adminMvc.perform(post(backtestPath(draftV2, UUID.randomUUID().toString())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BATCH_RUN_NOT_FOUND"));
    }

    @Test
    void batchMustBeCompleted() throws Exception {
        String draft = createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = addPhaseP1(adminMvc, draft, objectMapper);
        addRule(adminMvc, draft, phaseId, shadowRuleBody());
        ApprovedRecipeContext live = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        approveVersion(admin2Mvc, live.versionId());
        String running = startRunningBatch(operatorMvc, objectMapper, live.versionId(), "M67-RUNNING");
        adminMvc.perform(post(backtestPath(draft, running)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BACKTEST_BATCH_NOT_COMPLETED"));
    }

    @Test
    void recipeLineMismatchDoesNotTouchLatestTagCache() throws Exception {
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_C",
                40.0,
                "GOOD",
                Instant.now(),
                AlarmSeverity.NONE,
                null,
                "FLOAT",
                false));
        var cachedBefore = latestTagCache.get("INDORE", "LINE-01", "REACTOR_TEMP_C");

        MvcResult puneRecipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"PUNE","lineId":"LINE-01","code":"M67-PUNE-%s","name":"Pune"}
                                """
                                        .formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn();
        String puneRecipeId =
                objectMapper.readTree(puneRecipe.getResponse().getContentAsString()).get("id").asText();
        String draft = createDraftVersion(adminMvc, puneRecipeId, objectMapper);
        String phaseId = addPhaseP1(adminMvc, draft, objectMapper);
        addRule(adminMvc, draft, phaseId, shadowRuleBody());

        adminMvc.perform(post(backtestPath(draft, seed.batchRunId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECIPE_LINE_MISMATCH"));

        assertThat(latestTagCache.get("INDORE", "LINE-01", "REACTOR_TEMP_C")).isEqualTo(cachedBefore);
    }

    @Test
    void windowTooLargeAndSampleTruncation() throws Exception {
        jdbc.update(
                "UPDATE batch_run SET ended_at = started_at + INTERVAL '30 days' WHERE id = ?::uuid",
                seed.batchRunId());
        String draft = createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = addPhaseP1(adminMvc, draft, objectMapper);
        addRule(adminMvc, draft, phaseId, shadowRuleBody());
        adminMvc.perform(post(backtestPath(draft, seed.batchRunId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BACKTEST_WINDOW_TOO_LARGE"));

        jdbc.update(
                "UPDATE batch_run SET ended_at = started_at + INTERVAL '2 hours' WHERE id = ?::uuid",
                seed.batchRunId());
        adminMvc.perform(post(backtestPath(draft, seed.batchRunId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.window.truncated").value(true))
                .andExpect(jsonPath("$.window.samplesScanned").value(10));
    }

    @Test
    void replayRunsOutsideDbTransaction() throws Exception {
        String draft = createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = addPhaseP1(adminMvc, draft, objectMapper);
        addRule(adminMvc, draft, phaseId, shadowRuleBody());
        double resetsBefore = counterTotal(meterRegistry, "recipe.derivative.window.resets");
        adminMvc.perform(post(backtestPath(draft, seed.batchRunId()))).andExpect(status().isOk());
        assertThat(counterTotal(meterRegistry, "recipe.derivative.window.resets")).isEqualTo(resetsBefore);
    }

    private static String shadowRuleBody() {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "shadow-m67",
                  "name": "Shadow",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 55.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 30,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
    }
}
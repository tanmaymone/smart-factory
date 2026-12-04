package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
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
@Tag("SF-M67-01")
class RecipeBacktestApiIT extends RecipeM67TestSupport {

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
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private MeterRegistry meterRegistry;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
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
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m67api@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m67api"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m67api@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m67api"));
        seed = seedCompletedBatchWithRamp(adminMvc, admin2Mvc, operatorMvc, objectMapper, Instant.now().minusSeconds(900));
    }

    @Test
    void shadowBacktestParityAndZeroSideEffects() throws Exception {
        long execBefore = countExecLogs(jdbc, UUID.fromString(seed.batchRunId()));
        long proposalsBefore = tableCount(jdbc, "recipe_command_proposal");
        long auditBefore = tableCount(jdbc, "command_audit_logs");
        long telemetryBefore = tableCount(jdbc, "telemetry_history");
        double windowResetsBefore = counterTotal(meterRegistry, "recipe.derivative.window.resets");
        double triggersBefore = counterTotal(meterRegistry, "recipe.rule.triggers");
        double tripsBefore = counterTotal(meterRegistry, "recipe.auto.circuit.trips");

        String draftV2 = createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = addPhaseP1(adminMvc, draftV2, objectMapper);
        addRule(adminMvc, draftV2, phaseId, shadowRuleBody());
        addRule(adminMvc, draftV2, phaseId, autoRuleBody());

        try (MqttCommandTap mqtt = attachMqttCommandTap(brokerUrl(mosquitto))) {
            MvcResult result = adminMvc.perform(post(backtestPath(draftV2, seed.batchRunId())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.effectiveExecutionMode").value("SHADOW"))
                    .andReturn();
            JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
            assertThat(body.get("triggers").size()).as("backtest triggers").isGreaterThan(0);
            for (JsonNode trigger : body.get("triggers")) {
                assertThat(trigger.get("effectiveExecutionMode").asText()).isEqualTo("SHADOW");
            }
            assertThat(body.get("phaseAlignment")).isNotEmpty();
            assertThat(body.get("phaseAlignment").get(0).get("matchStrategy").asText())
                    .isEqualTo("MATCH_BY_CODE");
            long summaryTriggers = 0;
            for (JsonNode summary : body.get("ruleSummaries")) {
                summaryTriggers += summary.get("triggerCount").asLong();
            }
            assertThat(summaryTriggers).isEqualTo(body.get("window").get("totalTriggers").asLong());
            assertThat(mqtt.size()).isZero();
        }

        assertThat(countExecLogs(jdbc, UUID.fromString(seed.batchRunId()))).isEqualTo(execBefore);
        assertThat(tableCount(jdbc, "recipe_command_proposal")).isEqualTo(proposalsBefore);
        assertThat(tableCount(jdbc, "command_audit_logs")).isEqualTo(auditBefore);
        assertThat(tableCount(jdbc, "telemetry_history")).isEqualTo(telemetryBefore);
        assertThat(counterTotal(meterRegistry, "recipe.derivative.window.resets")).isEqualTo(windowResetsBefore);
        assertThat(counterTotal(meterRegistry, "recipe.rule.triggers")).isEqualTo(triggersBefore);
        assertThat(counterTotal(meterRegistry, "recipe.auto.circuit.trips")).isEqualTo(tripsBefore);
    }

    private static String shadowRuleBody() {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "shadow-backtest",
                  "name": "Shadow ramp",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 49.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 60,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
    }

    private static String autoRuleBody() {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "auto-sim",
                  "name": "Auto sim",
                  "priority": 20,
                  "executionMode": "AUTO_COMMAND",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 50.5
                  },
                  "action": {
                    "targetTagCode": "REACTOR_TEMP_SP",
                    "calculationMode": "DELTA_FROM_LIVE",
                    "value": 8.0,
                    "reasonTemplate": "Backtest {ruleKey}"
                  },
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "maxDeltaPerCommand": 1.0,
                  "maxAutoCommandsPerHour": 10,
                  "maxAutoCommandsPerBatch": 10,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
    }
}
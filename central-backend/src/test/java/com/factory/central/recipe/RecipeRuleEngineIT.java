package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M63")
class RecipeRuleEngineIT extends RecipeM63TestSupport {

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

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;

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
                        "admin2-m63eng@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m63eng"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m63eng@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m63eng"));
    }

    @Test
    void sfM6301ShadowDwellCooldownZeroSideEffects() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String ruleBody =
                """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "shadow-ramp",
                  "name": "Shadow ramp",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "ALL",
                    "conditions": [
                      {
                        "type": "PREDICATE",
                        "metric": "D1",
                        "tagCode": "REACTOR_TEMP_C",
                        "operator": "GT",
                        "threshold": 0.5,
                        "minR2": 0.85
                      },
                      {
                        "type": "PREDICATE",
                        "metric": "VALUE",
                        "tagCode": "REACTOR_TEMP_C",
                        "operator": "GT",
                        "threshold": 60.0
                      }
                    ]
                  },
                  "action": {},
                  "dwellSeconds": 6,
                  "cooldownSeconds": 30,
                  "ownerActorId": "bootstrap-admin",
                  "enabled": true
                }
                """;
        String ruleId = addRule(adminMvc, recipe.versionId(), recipe.phaseId(), ruleBody);
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId = startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M63-TC1");
        UUID batchUuid = UUID.fromString(batchId);

        try (MqttCommandTap mqtt = attachMqttCommandTap(brokerUrl(mosquitto))) {
            Instant t0 = Instant.now().minusSeconds(30);
            ingestLinearRamp(adminMvc, 52.0, 1.25, t0);
            await().pollDelay(Duration.ofMillis(800)).atMost(Duration.ofSeconds(12)).until(() -> true);
            Instant live = Instant.now();
            ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", live.minusSeconds(4), live);
            ingestTemp(adminMvc, objectMapper, 55.0, "GOOD", live, live);
            assertThat(countExecLogs(jdbc, batchUuid)).isZero();

            ingestTemp(adminMvc, objectMapper, 65.0, "BAD", live.plusSeconds(1), live.plusSeconds(1));
            ingestTemp(
                    adminMvc,
                    objectMapper,
                    65.0,
                    "GOOD",
                    live.minusSeconds(120),
                    live.plusSeconds(2));
            assertThat(countExecLogs(jdbc, batchUuid)).isZero();

            Instant ramp = Instant.now();
            for (int i = 0; i < 8; i++) {
                Instant ts = ramp.plusSeconds(i);
                ingestTemp(adminMvc, objectMapper, 62.0 + i, "GOOD", ts, ts);
                await().pollDelay(Duration.ofMillis(250)).until(() -> true);
            }
            awaitExecLogCount(jdbc, batchUuid, 1, Duration.ofSeconds(25));
            assertThat(countExecLogsWithOutcome(jdbc, batchUuid, "SHADOW_MATCHED")).isEqualTo(1);

            Instant more = Instant.now();
            for (int i = 0; i < 6; i++) {
                Instant ts = more.plusSeconds(i);
                ingestTemp(adminMvc, objectMapper, 70.0, "GOOD", ts, ts);
                await().pollDelay(Duration.ofMillis(200)).until(() -> true);
            }
            await().atMost(Duration.ofSeconds(10)).until(() -> countExecLogs(jdbc, batchUuid) == 1);

            assertThat(countProposals(jdbc, batchUuid, "PENDING")).isZero();
            assertThat(countAuditLogs(jdbc)).isZero();
            assertThat(mqtt.size()).isZero();
        }

        assertV17AppendOnlyTriggers(jdbc, batchUuid, UUID.fromString(ruleId));
    }
}
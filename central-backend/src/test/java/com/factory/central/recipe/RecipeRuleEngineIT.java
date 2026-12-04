package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
        registry.add("app.recipe.rule.eval-pool-size", () -> "1");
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
    @Autowired private BatchSignalEngine batchSignalEngine;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeDomainAndReconcile(jdbc, batchSignalEngine);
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

    @AfterEach
    void tearDown() throws Exception {
        if (operatorMvc != null) {
            cleanupIndoreLineAfterTest(operatorMvc, jdbc, batchSignalEngine);
        } else {
            reconcileIndoreLineAfterPurge(batchSignalEngine);
        }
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
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
        String ruleId = addRule(adminMvc, recipe.versionId(), recipe.phaseId(), ruleBody);
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId =
                startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M63-TC1", batchSignalEngine);
        UUID batchUuid = UUID.fromString(batchId);

        try (MqttCommandTap mqtt = attachMqttCommandTap(brokerUrl(mosquitto))) {
            // maxLiveSkewMs=30s: keep source timestamps within 30s of server ingest (not replay-ignored).
            Instant base = Instant.now().minusSeconds(25);
            ingestLinearRamp(adminMvc, 52.0, 1.0, base, 6);
            ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", base.plusSeconds(7), base.plusSeconds(7));
            ingestTemp(adminMvc, objectMapper, 55.0, "GOOD", base.plusSeconds(8), base.plusSeconds(8));
            assertThat(countExecLogs(jdbc, batchUuid)).isZero();

            ingestTemp(adminMvc, objectMapper, 65.0, "BAD", base.plusSeconds(9), base.plusSeconds(9));
            ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", base.plusSeconds(10), base.plusSeconds(10));
            assertThat(countExecLogs(jdbc, batchUuid)).isZero();

            Instant dwellStart = base.plusSeconds(11);
            ingestLinearRamp(adminMvc, 62.0, 1.0, dwellStart, 12);
            Instant dwellTail = Instant.now();
            ingestTemp(adminMvc, objectMapper, 73.0, "GOOD", dwellTail, dwellTail);
            awaitExecLogCount(jdbc, batchUuid, 1, Duration.ofSeconds(10), batchSignalEngine);
            assertThat(countExecLogsWithOutcome(jdbc, batchUuid, "SHADOW_MATCHED")).isEqualTo(1);

            Instant cooldownStart = Instant.now().minusSeconds(5);
            ingestLinearRamp(adminMvc, 70.0, 1.0, cooldownStart, 6);
            await().atMost(Duration.ofSeconds(8)).until(() -> countExecLogs(jdbc, batchUuid) == 1);

            assertThat(countProposals(jdbc, batchUuid, "PENDING")).isZero();
            assertThat(countAuditLogs(jdbc)).isZero();
            assertThat(mqtt.size()).isZero();
        }

        assertV17AppendOnlyTriggers(jdbc, batchUuid, UUID.fromString(ruleId));
    }
}
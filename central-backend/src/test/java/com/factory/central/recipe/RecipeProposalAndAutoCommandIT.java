package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.recipe.service.AutoCommandCircuitBreaker;
import com.factory.central.recipe.service.RecipeProposalExpirySweeper;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
@Tag("SF-M63")
class RecipeProposalAndAutoCommandIT extends RecipeM63TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.auto-command-enabled", () -> "true");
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
    @Autowired private RecipeProposalExpirySweeper proposalExpirySweeper;
    @Autowired private BatchSignalEngine batchSignalEngine;
    @Autowired private AutoCommandCircuitBreaker circuitBreaker;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;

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
                        "admin2-m63prop@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m63prop"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m63prop@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m63prop"));
        supervisorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "supervisor-m63prop@factory.com",
                        ActorRole.SUPERVISOR,
                        "supervisor-m63prop"));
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
    void sfM6302ProposalCasExpiryAndAuditImmutability() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String ruleId = addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "propose-sp",
                  "name": "Propose SP",
                  "priority": 10,
                  "executionMode": "PROPOSE_COMMAND",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 61.0
                  },
                  "action": {
                    "targetTagCode": "REACTOR_TEMP_SP",
                    "calculationMode": "ABSOLUTE",
                    "value": 45.0,
                    "proposalTtlSeconds": 60,
                    "reasonTemplate": "Propose {proposedValue} for {ruleKey}"
                  },
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """);
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId =
                startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M63-TC2", batchSignalEngine);
        UUID batchUuid = UUID.fromString(batchId);

        Instant now = Instant.now();
        ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", now, now);
        ingestTemp(adminMvc, objectMapper, 65.5, "GOOD", now.plusSeconds(1), now.plusSeconds(1));
        await().atMost(Duration.ofSeconds(20))
                .until(() -> countProposals(jdbc, batchUuid, "PENDING") == 1);
        assertThat(countExecLogsWithOutcome(jdbc, batchUuid, "PROPOSAL_CREATED")).isGreaterThanOrEqualTo(1);
        ingestTemp(adminMvc, objectMapper, 66.0, "GOOD", now.plusSeconds(2), now.plusSeconds(2));
        await().atMost(Duration.ofSeconds(15))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "PROPOSAL_DEDUPLICATED") >= 1);

        UUID proposalId = jdbc.queryForObject(
                "SELECT id FROM recipe_command_proposal WHERE batch_run_id = ? AND status = 'PENDING'",
                UUID.class,
                batchUuid);

        long auditBefore = countAuditLogs(jdbc);
        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"REACTOR_TEMP_SP",
                                  "targetValue":46.5,
                                  "requestedBy":"fake-actor",
                                  "reason":"accept proposal",
                                  "proposalId":"%s"
                                }
                                """
                                        .formatted(proposalId)))
                .andExpect(status().isAccepted());

        String proposalStatus = jdbc.queryForObject(
                "SELECT status FROM recipe_command_proposal WHERE id = ?", String.class, proposalId);
        assertThat(proposalStatus).isIn("ACCEPTED", "MODIFIED_ACCEPTED");
        UUID commandId = jdbc.queryForObject(
                "SELECT command_id FROM recipe_command_proposal WHERE id = ?", UUID.class, proposalId);
        assertThat(commandId).isNotNull();
        assertThat(jdbc.queryForObject(
                        "SELECT origin_type FROM command_audit_logs WHERE command_id = ?",
                        String.class,
                        commandId))
                .isEqualTo("RECIPE_PROPOSED");
        assertThat(jdbc.queryForObject(
                        "SELECT requested_by FROM command_audit_logs WHERE command_id = ?",
                        String.class,
                        commandId))
                .isEqualTo("operator-m63prop@factory.com");
        assertOriginImmutability(jdbc, commandId);

        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"REACTOR_TEMP_SP",
                                  "targetValue":46.5,"requestedBy":"operator-m63prop@factory.com",
                                  "reason":"dup","proposalId":"%s"
                                }
                                """
                                        .formatted(proposalId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_NOT_PENDING"));
        assertThat(countAuditLogs(jdbc)).isEqualTo(auditBefore + 1);

        RecipeM67TestSupport.completeBatch(operatorMvc, batchId);
        reconcileIndoreLineAfterPurge(batchSignalEngine);

        ApprovedRecipeContext r2 = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        addRule(
                adminMvc,
                r2.versionId(),
                r2.phaseId(),
                proposeRuleBody("propose-short", 15));
        approveVersion(admin2Mvc, r2.versionId());
        String batch2 =
                startRunningBatch(operatorMvc, objectMapper, r2.versionId(), "M63-TC2-EXP", batchSignalEngine);
        UUID batch2Uuid = UUID.fromString(batch2);
        Instant t = Instant.now();
        ingestTemp(adminMvc, objectMapper, 70.0, "GOOD", t, t);
        await().atMost(Duration.ofSeconds(20)).until(() -> countProposals(jdbc, batch2Uuid, "PENDING") == 1);
        UUID shortProposal = jdbc.queryForObject(
                "SELECT id FROM recipe_command_proposal WHERE batch_run_id = ?", UUID.class, batch2Uuid);
        Instant expires = jdbc.queryForObject(
                "SELECT expires_at FROM recipe_command_proposal WHERE id = ?", Instant.class, shortProposal);
        proposalExpirySweeper.sweepExpired(expires.plusSeconds(1));
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                        "SELECT status FROM recipe_command_proposal WHERE id = ?",
                        String.class,
                        shortProposal)
                .equals("EXPIRED"));
        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"REACTOR_TEMP_SP",
                                  "targetValue":45.0,"requestedBy":"operator-m63prop@factory.com",
                                  "reason":"expired","proposalId":"%s"
                                }
                                """
                                        .formatted(shortProposal)))
                .andExpect(status().isConflict());
    }

    private static String proposeRuleBody(String ruleKey, int ttl) {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "%s",
                  "name": "Propose",
                  "priority": 20,
                  "executionMode": "PROPOSE_COMMAND",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 61.0
                  },
                  "action": {
                    "targetTagCode": "REACTOR_TEMP_SP",
                    "calculationMode": "ABSOLUTE",
                    "value": 45.0,
                    "proposalTtlSeconds": %d,
                    "reasonTemplate": "Propose {proposedValue}"
                  },
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """
                .formatted(ruleKey, ttl);
    }

    @Test
    void sfM6303AutoKillSwitchGatesRateAndInFlight() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                autoRuleBody("auto-main", 2.0, 5.0, 2, 2, 0));
        addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                autoRuleBody("auto-step", 10.0, 5.0, 10, 10, 10));
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId =
                startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M63-TC3", batchSignalEngine);
        UUID batchUuid = UUID.fromString(batchId);
        seedLiveSp(40.0);

        Instant t = Instant.now();
        ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", t, t);
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "DOWNGRADED_TO_PROPOSAL") >= 1);
        assertThat(countAuditLogs(jdbc)).isZero();

        operatorMvc.perform(put("/api/recipes/automation-policy/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isForbidden());
        supervisorMvc.perform(put("/api/recipes/automation-policy/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isOk());
        admin2Mvc.perform(put("/api/batches/" + batchId + "/automation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isForbidden());
        operatorMvc.perform(put("/api/batches/" + batchId + "/automation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isOk());

        operatorMvc.perform(post("/api/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","tagCode":"REACTOR_TEMP_SP",
                                  "targetValue":41.0,"requestedBy":"operator-m63prop@factory.com","reason":"in-flight"
                                }
                                """))
                .andExpect(status().isAccepted());
        ingestTemp(adminMvc, objectMapper, 66.0, "GOOD", t.plusSeconds(2), t.plusSeconds(2));
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "SKIPPED_IN_FLIGHT") >= 1);

        ackDispatchedSpCommands(jdbc);
        awaitNoInFlightReactorSpCommands(jdbc, Duration.ofSeconds(5));

        ingestTemp(adminMvc, objectMapper, 67.0, "GOOD", t.plusSeconds(3), t.plusSeconds(3));
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "AUTO_DISPATCHED") >= 1);
        ackDispatchedSpCommands(jdbc);
        awaitNoInFlightReactorSpCommands(jdbc, Duration.ofSeconds(5));
        seedLiveSp(43.0);

        Instant stepProbe = Instant.now();
        ingestTemp(adminMvc, objectMapper, 67.5, "GOOD", stepProbe, stepProbe);
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "AUTO_DISPATCHED") >= 2);
        ackDispatchedSpCommands(jdbc);
        awaitNoInFlightReactorSpCommands(jdbc, Duration.ofSeconds(5));

        Instant stepBlock = Instant.now();
        ingestTemp(adminMvc, objectMapper, 68.0, "GOOD", stepBlock, stepBlock);
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "BLOCKED_STEP_LIMIT") >= 1);

        for (int i = 0; i < 2; i++) {
            Instant ts = Instant.now().plusMillis(i * 200L);
            ingestTemp(adminMvc, objectMapper, 68.0 + i, "GOOD", ts, ts);
            ackDispatchedSpCommands(jdbc);
            awaitNoInFlightReactorSpCommands(jdbc, Duration.ofSeconds(5));
        }
        await().atMost(Duration.ofSeconds(12)).until(() -> jdbc.queryForObject(
                        "SELECT COUNT(*) FROM command_audit_logs WHERE origin_type = 'RECIPE_AUTO' AND batch_run_id = ?",
                        Long.class,
                        batchUuid)
                >= 2);
        Instant rateCap = Instant.now();
        ingestTemp(adminMvc, objectMapper, 70.0, "GOOD", rateCap, rateCap);
        await().atMost(Duration.ofSeconds(12))
                .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "BLOCKED_RATE_CAP") >= 1);
    }

    @Test
    void sfM6304AutoInterlockCircuitTripAndRearm() throws Exception {
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String ruleId = addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                autoRuleBody("auto-trip", 2.0, 20.0, 10, 10, 0));
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId =
                startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M63-TC4", batchSignalEngine);
        UUID batchUuid = UUID.fromString(batchId);
        supervisorMvc.perform(put("/api/recipes/automation-policy/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isOk());
        operatorMvc.perform(put("/api/batches/" + batchId + "/automation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"autoCommandEnabled\":true}"))
                .andExpect(status().isOk());

        seedReactorSpInletInterlock(jdbc);
        seedLiveSp(40.0);
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                0.0,
                "GOOD",
                Instant.now(),
                com.factory.central.cache.AlarmSeverity.NONE,
                null));
        try (MqttCommandTap mqtt = attachMqttCommandTap(brokerUrl(mosquitto))) {
            Instant t = Instant.now();
            for (int i = 0; i < 3; i++) {
                int expected = i + 1;
                ingestTemp(adminMvc, objectMapper, 65.0 + i, "GOOD", t.plusSeconds(i), t.plusSeconds(i));
                await().pollInterval(Duration.ofMillis(200))
                        .atMost(Duration.ofSeconds(20))
                        .until(() -> jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM command_audit_logs WHERE batch_run_id = ? AND origin_type = 'RECIPE_AUTO'",
                                        Long.class,
                                        batchUuid)
                                == expected);
                if (expected < 3) {
                    ackDispatchedSpCommands(jdbc);
                }
            }
            assertThat(jdbc.queryForObject(
                            "SELECT status FROM command_audit_logs WHERE batch_run_id = ? AND origin_type = 'RECIPE_AUTO' ORDER BY created_at DESC LIMIT 1",
                            String.class,
                            batchUuid))
                    .isEqualTo("REJECTED_INTERLOCK");
            assertThat(mqtt.size()).isZero();
            await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject(
                            "SELECT auto_circuit_open FROM batch_run WHERE id = ?", Boolean.class, batchUuid));
            assertThat(circuitBreaker.isOpen(batchUuid)).isTrue();

            latestTagCache.put(LatestTagState.initial(
                    "INDORE",
                    "LINE-01",
                    "VALVE_101_POS",
                    50.0,
                    "GOOD",
                    Instant.now(),
                    com.factory.central.cache.AlarmSeverity.NONE,
                    null));
            ingestTemp(adminMvc, objectMapper, 68.0, "GOOD", t.plusSeconds(5), t.plusSeconds(5));
            await().atMost(Duration.ofSeconds(20))
                    .until(() -> countExecLogsWithOutcome(jdbc, batchUuid, "BLOCKED_CIRCUIT_OPEN") >= 1);
            long auditCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE batch_run_id = ?", Long.class, batchUuid);
            assertThat(mqtt.size()).isZero();

            operatorMvc.perform(put("/api/batches/" + batchId + "/automation")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"autoCommandEnabled\":true}"))
                    .andExpect(status().isOk());
            assertThat(jdbc.queryForObject(
                            "SELECT auto_command_enabled FROM batch_run WHERE id = ?", Boolean.class, batchUuid))
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT auto_circuit_open FROM batch_run WHERE id = ?", Boolean.class, batchUuid))
                    .isFalse();
            batchSignalEngine.reconcileLine("INDORE", "LINE-01", 1L, false);
            circuitBreaker.reconcileBatch(batchUuid);
            assertThat(circuitBreaker.isOpen(batchUuid)).isFalse();
            assertThat(auditCount)
                    .isEqualTo(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM command_audit_logs WHERE batch_run_id = ?",
                                    Long.class,
                                    batchUuid));
        }
        assertV17AppendOnlyTriggers(jdbc, batchUuid, UUID.fromString(ruleId));
    }

    @Test
    @Tag("SF-CRIT-03")
    void criticalProposalStaysPendingUntilApprovalClaimsProposal() throws Exception {
        markReactorSpCritical(true);
        try {
            seedReactorSpInletInterlock(jdbc);
            latestTagCache.put(LatestTagState.initial(
                    "INDORE",
                    "LINE-01",
                    "VALVE_101_POS",
                    52.0,
                    "GOOD",
                    Instant.now(),
                    com.factory.central.cache.AlarmSeverity.NONE,
                    null));
            ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
            addRule(
                    adminMvc,
                    recipe.versionId(),
                    recipe.phaseId(),
                    proposeRuleBody("propose-critical-sp", 300));
            approveVersion(admin2Mvc, recipe.versionId());
            String batchId = startRunningBatch(
                    operatorMvc, objectMapper, recipe.versionId(), "M63-CRIT-PROP", batchSignalEngine);
            UUID batchUuid = UUID.fromString(batchId);
            Instant now = Instant.now();
            ingestTemp(adminMvc, objectMapper, 65.0, "GOOD", now, now);
            ingestTemp(adminMvc, objectMapper, 65.5, "GOOD", now.plusSeconds(1), now.plusSeconds(1));
            await().atMost(Duration.ofSeconds(20))
                    .until(() -> countProposals(jdbc, batchUuid, "PENDING") == 1);

            UUID proposalId = jdbc.queryForObject(
                    "SELECT id FROM recipe_command_proposal WHERE batch_run_id = ? AND status = 'PENDING'",
                    UUID.class,
                    batchUuid);
            long auditBefore = countAuditLogs(jdbc);

            var staged = operatorMvc.perform(post("/api/commands")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {
                                      "siteId":"INDORE","lineId":"LINE-01","tagCode":"REACTOR_TEMP_SP",
                                      "targetValue":45.0,
                                      "reason":"critical proposal apply",
                                      "proposalId":"%s"
                                    }
                                    """
                                            .formatted(proposalId)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                    .andExpect(jsonPath("$.approvalRequestId").exists())
                    .andExpect(jsonPath("$.commandId").doesNotExist())
                    .andReturn();

            assertThat(jdbc.queryForObject(
                            "SELECT status FROM recipe_command_proposal WHERE id = ?",
                            String.class,
                            proposalId))
                    .isEqualTo("PENDING");
            assertThat(jdbc.queryForObject(
                            "SELECT command_id FROM recipe_command_proposal WHERE id = ?", UUID.class, proposalId))
                    .isNull();
            assertThat(countAuditLogs(jdbc)).isEqualTo(auditBefore);

            String approvalId = objectMapper
                    .readTree(staged.getResponse().getContentAsString())
                    .get("approvalRequestId")
                    .asText();
            seedLiveSp(45.0);
            latestTagCache.put(LatestTagState.initial(
                    "INDORE",
                    "LINE-01",
                    "VALVE_101_POS",
                    52.0,
                    "GOOD",
                    Instant.now(),
                    com.factory.central.cache.AlarmSeverity.NONE,
                    null));
            supervisorMvc.perform(post("/api/commands/approvals/" + approvalId + "/approve"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.commandId").exists())
                    .andExpect(jsonPath("$.status").value("VALIDATED_DISPATCHED"));

            String proposalStatus = jdbc.queryForObject(
                    "SELECT status FROM recipe_command_proposal WHERE id = ?", String.class, proposalId);
            assertThat(proposalStatus).isIn("ACCEPTED", "MODIFIED_ACCEPTED");
            UUID commandId = jdbc.queryForObject(
                    "SELECT command_id FROM recipe_command_proposal WHERE id = ?", UUID.class, proposalId);
            assertThat(commandId).isNotNull();
            assertThat(jdbc.queryForObject(
                            "SELECT proposal_id FROM command_audit_logs WHERE command_id = ?",
                            UUID.class,
                            commandId))
                    .isEqualTo(proposalId);
            assertThat(jdbc.queryForObject(
                            "SELECT origin_type FROM command_audit_logs WHERE command_id = ?",
                            String.class,
                            commandId))
                    .isEqualTo("RECIPE_PROPOSED");
            assertThat(countAuditLogs(jdbc)).isEqualTo(auditBefore + 1);
            assertOriginImmutability(jdbc, commandId);
        } finally {
            markReactorSpCritical(false);
        }
    }

    private void markReactorSpCritical(boolean critical) throws Exception {
        JsonNode tags = objectMapper.readTree(adminMvc.perform(get("/api/registry/tags")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        JsonNode sp = null;
        for (JsonNode tag : tags) {
            if ("REACTOR_TEMP_SP".equals(tag.get("tagCode").asText())) {
                sp = tag;
                break;
            }
        }
        if (sp == null) {
            throw new AssertionError("REACTOR_TEMP_SP not found");
        }
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("siteId", sp.get("siteId").asText());
        body.put("lineId", sp.get("lineId").asText());
        body.put("tagCode", sp.get("tagCode").asText());
        body.put("description", sp.get("description").asText());
        body.put("protocol", sp.get("protocol").asText());
        body.put("endpointUrl", sp.get("endpointUrl").asText());
        body.put("externalAddress", sp.get("externalAddress").asText());
        body.put("dataType", sp.get("dataType").asText());
        body.put("unit", sp.get("unit").asText());
        body.put("writable", sp.get("writable").asBoolean());
        body.put("minValue", sp.get("minValue").asDouble());
        body.put("maxValue", sp.get("maxValue").asDouble());
        body.put("deadband", sp.get("deadband").asDouble());
        body.put("warningLow", sp.get("warningLow").isNull() ? null : sp.get("warningLow").asDouble());
        body.put("warningHigh", sp.get("warningHigh").isNull() ? null : sp.get("warningHigh").asDouble());
        body.put("criticalLow", sp.get("criticalLow").isNull() ? null : sp.get("criticalLow").asDouble());
        body.put("criticalHigh", sp.get("criticalHigh").isNull() ? null : sp.get("criticalHigh").asDouble());
        body.put("interlockRuleKey", com.factory.central.command.InletValveOpenInterlockRule.KEY);
        body.put("critical", critical);
        body.put("lifecycle", sp.get("lifecycle").asText());
        adminMvc.perform(put("/api/registry/tags/" + sp.get("id").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.critical").value(critical));
    }

    private void seedLiveSp(double value) {
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_SP",
                value,
                "GOOD",
                Instant.now(),
                com.factory.central.cache.AlarmSeverity.NONE,
                null,
                "FLOAT",
                true));
    }

    private static String autoRuleBody(
            String ruleKey,
            double delta,
            double maxDelta,
            int hourly,
            int perBatch,
            int priority) {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "%s",
                  "name": "Auto %s",
                  "priority": %d,
                  "executionMode": "AUTO_COMMAND",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 61.0
                  },
                  "action": {
                    "targetTagCode": "REACTOR_TEMP_SP",
                    "calculationMode": "DELTA_FROM_LIVE",
                    "value": %s,
                    "reasonTemplate": "Auto {ruleKey} -> {proposedValue}"
                  },
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "maxDeltaPerCommand": %s,
                  "maxAutoCommandsPerHour": %d,
                  "maxAutoCommandsPerBatch": %d,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """
                .formatted(ruleKey, ruleKey, priority, delta, maxDelta, hourly, perBatch);
    }
}
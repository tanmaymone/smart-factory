package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.github.f4b6a3.uuid.UuidCreator;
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
@Tag("SF-M69")
class RecipeRuleExecutionsEnrichmentIT extends RecipeM63TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired MockMvc springMvc;
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcTemplate jdbc;
    @Autowired EdgeHealthCache edgeHealthCache;
    @Autowired BatchSignalEngine batchSignalEngine;
    @Autowired ActorRepository actorRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    MockMvc operatorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeDomainAndReconcile(jdbc, batchSignalEngine);
        seedOnlineEdge(edgeHealthCache, "INDORE");
        MockMvc adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        MockMvc admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m69exec@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m69exec"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m69exec@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m69exec"));
        ApprovedRecipeContext recipe = createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String ruleId = addRule(
                adminMvc,
                recipe.versionId(),
                recipe.phaseId(),
                """
                {
                  "phaseId":"__PHASE_ID__","ruleKey":"enrich","name":"E","priority":1,
                  "executionMode":"SHADOW",
                  "condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"REACTOR_TEMP_C","operator":"GT","threshold":1},
                  "action":{"targetTagCode":null,"calculationMode":null,"value":null,"proposalTtlSeconds":null,"reasonTemplate":null},
                  "dwellSeconds":0,"cooldownSeconds":0,"ownerActorId":"admin@factory.com","enabled":true
                }
                """);
        approveVersion(admin2Mvc, recipe.versionId());
        String batchId =
                startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "M69-EXEC");
        seedExecutionAndAuditRows(UUID.fromString(batchId), UUID.fromString(ruleId), UUID.fromString(recipe.phaseId()));
    }

    @Test
    void sfM69RuleExecutionsExposeCommandStatusEnrichment() throws Exception {
        String batchId = jdbc.queryForObject(
                "SELECT id::text FROM batch_run WHERE batch_code = 'M69-EXEC'", String.class);

        operatorMvc.perform(get("/api/batches/" + batchId + "/rule-executions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.outcome == 'AUTO_DISPATCHED' && @.commandStatus == 'ACKED')]")
                        .exists())
                .andExpect(jsonPath("$.items[?(@.commandStatus == 'FAILED_EDGE' && @.commandRejectionReason == 'edge down')]")
                        .exists())
                .andExpect(jsonPath("$.items[?(@.commandStatus == 'TIMEOUT')]").exists())
                .andExpect(jsonPath("$.items[?(@.commandStatus == 'VALIDATED_DISPATCHED')]").exists())
                .andExpect(jsonPath("$.items[?(@.outcome == 'SHADOW_MATCHED' && @.commandId == null && @.commandStatus == null)]")
                        .exists());
    }

    private void seedExecutionAndAuditRows(UUID batchId, UUID ruleId, UUID phaseId) {
        UUID acked = UuidCreator.getTimeOrderedEpoch();
        UUID failed = UuidCreator.getTimeOrderedEpoch();
        UUID timeout = UuidCreator.getTimeOrderedEpoch();
        UUID dispatched = UuidCreator.getTimeOrderedEpoch();
        Instant now = Instant.now();
        insertAudit(acked, batchId, ruleId, "ACKED", null, now);
        insertAudit(failed, batchId, ruleId, "FAILED_EDGE", "edge down", now);
        insertAudit(timeout, batchId, ruleId, "TIMEOUT", null, now);
        insertAudit(dispatched, batchId, ruleId, "VALIDATED_DISPATCHED", null, now);
        withExecutionLogTriggerDisabled(() -> {
            insertLog(UuidCreator.getTimeOrderedEpoch(), batchId, ruleId, phaseId, "AUTO_COMMAND", "AUTO_DISPATCHED", acked, now);
            insertLog(
                    UuidCreator.getTimeOrderedEpoch(),
                    batchId,
                    ruleId,
                    phaseId,
                    "AUTO_COMMAND",
                    "AUTO_DISPATCHED",
                    failed,
                    now.plusMillis(1));
            insertLog(
                    UuidCreator.getTimeOrderedEpoch(),
                    batchId,
                    ruleId,
                    phaseId,
                    "AUTO_COMMAND",
                    "AUTO_DISPATCHED",
                    timeout,
                    now.plusMillis(2));
            insertLog(
                    UuidCreator.getTimeOrderedEpoch(),
                    batchId,
                    ruleId,
                    phaseId,
                    "AUTO_COMMAND",
                    "AUTO_DISPATCHED",
                    dispatched,
                    now.plusMillis(3));
            insertLog(
                    UuidCreator.getTimeOrderedEpoch(),
                    batchId,
                    ruleId,
                    phaseId,
                    "SHADOW",
                    "SHADOW_MATCHED",
                    null,
                    now.plusMillis(4));
        });
    }

    private void insertAudit(UUID commandId, UUID batchId, UUID ruleId, String status, String rejection, Instant at) {
        jdbc.update(
                """
                INSERT INTO command_audit_logs (
                  command_id, site_id, line_id, tag_code, requested_value, requested_by, reason,
                  status, rejection_reason, created_at, batch_run_id, origin_type, recipe_rule_id)
                VALUES (?, 'INDORE', 'LINE-01', 'REACTOR_TEMP_SP', '45', 'system:test', 'it', ?, ?, ?, ?, 'RECIPE_AUTO', ?)
                """,
                commandId,
                status,
                rejection,
                java.sql.Timestamp.from(at),
                batchId,
                ruleId);
    }

    private void insertLog(
            UUID id,
            UUID batchId,
            UUID ruleId,
            UUID phaseId,
            String mode,
            String outcome,
            UUID commandId,
            Instant at) {
        jdbc.update(
                """
                INSERT INTO recipe_rule_execution_log (
                  id, batch_run_id, recipe_rule_id, phase_id, triggered_at, input_vector_jsonb,
                  execution_mode, outcome, detail, command_id, proposal_id)
                VALUES (?, ?, ?, ?, ?, '{}'::jsonb, ?, ?, NULL, ?, NULL)
                """,
                id,
                batchId,
                ruleId,
                phaseId,
                java.sql.Timestamp.from(at),
                mode,
                outcome,
                commandId);
    }

    private void withExecutionLogTriggerDisabled(Runnable action) {
        jdbc.execute("ALTER TABLE recipe_rule_execution_log DISABLE TRIGGER trg_recipe_rule_execution_log_append_only");
        try {
            action.run();
        } finally {
            jdbc.execute("ALTER TABLE recipe_rule_execution_log ENABLE TRIGGER trg_recipe_rule_execution_log_append_only");
        }
    }
}
package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.batchai.BatchAiM65TestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.registry.LineRepository;
import static com.factory.central.recipe.RecipeM61TestSupport.activateLine;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.awaitility.Awaitility;
import java.time.Duration;
import java.util.UUID;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.eclipse.milo.opcua.sdk.client.OpcUaClient;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.NodeId;
import org.eclipse.milo.opcua.stack.core.types.enumerated.TimestampsToReturn;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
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

/**
 * M6.7 sign-off smoke. {@code SF-M67-PROSYS} may be skipped when Prosys is down; that skip does not close M6.7 —
 * record a passing Prosys run before production sign-off (see RECIPE_AND_BATCH_AI_PLAYBOOK.md).
 */
@SpringBootTest(properties = {"app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Import(BatchAiM65TestSupport.StubLlmConfiguration.class)
@Tag("SF-M67")
class RecipeAndBatchAiSignOffSmokeIT extends BatchAiM65TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registerBatchAiEnabled(registry);
        registry.add("app.recipe.rule.eval-pool-size", () -> "1");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LineRepository lineRepository;
    @Autowired private SiteRepository siteRepository;
    @Autowired private TagMappingRepository tagRepository;
    @Autowired private ActorRepository actors;
    @Autowired private PasswordEncoder encoder;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private LatestTagCache latestTagCache;
    @Autowired private BatchSignalEngine batchSignalEngine;

    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
    private MockMvc operatorMvc;

    @BeforeEach
    void setUp() throws Exception {
        LLM_STUB.set(BatchAiM65TestSupport::defaultValidLlmOutput);
        RecipeM63TestSupport.purgeRecipeDomainAndReconcile(jdbc, batchSignalEngine);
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
        RecipeM63TestSupport.clearReactorSpInletInterlock(jdbc);
        adminMvc = recipeAdminMvc(springMvc, ctx);
        admin2Mvc = recipeApproverMvc(springMvc, ctx, actors, encoder, "signoff");
        operatorMvc = operatorMvc(springMvc, ctx, actors, encoder);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (operatorMvc != null) {
            RecipeM63TestSupport.cleanupIndoreLineAfterTest(operatorMvc, jdbc, batchSignalEngine);
        } else {
            RecipeM63TestSupport.reconcileIndoreLineAfterPurge(batchSignalEngine);
        }
    }

    @Test
    @Tag("SF-M67-04")
    void deterministicSignOffBacktestAndPrometheus() throws Exception {
        upsertLineProcess(adminMvc);
        var valveTag = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "VALVE_101_POS")
                .orElseThrow();
        upsertValveSemantics(adminMvc, valveTag.getId(), true);
        RecipeM67TestSupport.CompletedBatchSeed seed = RecipeM67TestSupport.seedCompletedBatchWithRamp(
                adminMvc, admin2Mvc, operatorMvc, objectMapper, Instant.now().minusSeconds(800));
        String draftV2 = RecipeM67TestSupport.createDraftVersion(adminMvc, seed.recipeId(), objectMapper);
        String phaseId = RecipeM67TestSupport.addPhaseP1(adminMvc, draftV2, objectMapper);
        RecipeM63TestSupport.addRule(adminMvc, draftV2, phaseId, shadowRuleBody());
        long execBefore = RecipeM63TestSupport.countExecLogs(jdbc, java.util.UUID.fromString(seed.batchRunId()));
        adminMvc.perform(post(RecipeM67TestSupport.backtestPath(draftV2, seed.batchRunId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveExecutionMode").value("SHADOW"));
        assertThat(RecipeM63TestSupport.countExecLogs(jdbc, java.util.UUID.fromString(seed.batchRunId())))
                .isEqualTo(execBefore);

        springMvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
        adminMvc.perform(post("/api/recipes/versions/" + draftV2 + "/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));
    }

    @Test
    @Tag("SF-M67-PROSYS")
    void liveProsysTcpAndOpcRead() throws Exception {
        Assumptions.assumeTrue(
                prosysAcceptingTcp(),
                "Prosys not accepting TCP on localhost:53530 — skipped run does NOT close M6.7 sign-off");
        String endpointUrl = "opc.tcp://localhost:53530/OPCUA/SimulationServer";
        var recipe = RecipeM63TestSupport.createApprovedRecipeWithPhase(adminMvc, admin2Mvc, objectMapper);
        String phaseId = recipe.phaseId();
        String ruleBody = prosysShadowRuleBody().replace("__PHASE_ID__", phaseId);
        RecipeM63TestSupport.addRule(adminMvc, recipe.versionId(), phaseId, ruleBody);
        RecipeM63TestSupport.approveVersion(admin2Mvc, recipe.versionId());
        String batchId = RecipeM63TestSupport.startRunningBatch(operatorMvc, objectMapper, recipe.versionId(), "PROSYS-SIGNOFF", batchSignalEngine);
        UUID batchUuid = UUID.fromString(batchId);
        long execBefore = RecipeM63TestSupport.countExecLogs(jdbc, batchUuid);

        OpcUaClient client = OpcUaClient.create(endpointUrl);
        try {
            client.connectAsync().get(8, TimeUnit.SECONDS);
            int ns = resolveProsysSimulationNamespace(client);
            NodeId counter = new NodeId(ns, 1001);
            NodeId temp = new NodeId(ns, 1002);
            DataValue probe = client.readValue(0.0, TimestampsToReturn.Both, counter);
            assertThat(probe.getStatusCode().isGood()).isTrue();
            assertThat(probe.getValue().getValue()).isNotNull();

            Instant base = Instant.now();
            for (int i = 0; i < 12; i++) {
                DataValue sample = client.readValue(0.0, TimestampsToReturn.Both, temp);
                assertThat(sample.getStatusCode().isGood()).isTrue();
                Object raw = sample.getValue().getValue();
                assertThat(raw).isInstanceOf(Number.class);
                double pv = ((Number) raw).doubleValue();
                Instant ts = base.plusSeconds(i);
                RecipeM63TestSupport.ingestTemp(adminMvc, objectMapper, pv, "GOOD", ts, ts);
            }
            Instant liveTail = Instant.now();
            RecipeM63TestSupport.ingestTemp(adminMvc, objectMapper, 75.0, "GOOD", liveTail, liveTail);
        } finally {
            client.disconnectAsync().get(5, TimeUnit.SECONDS);
        }

        Awaitility.await()
                .atMost(Duration.ofSeconds(12))
                .until(() -> RecipeM63TestSupport.countExecLogs(jdbc, batchUuid) > execBefore);
        long execAfterLive = RecipeM63TestSupport.countExecLogs(jdbc, batchUuid);
        RecipeM67TestSupport.completeBatch(operatorMvc, batchId);
        RecipeM63TestSupport.reconcileIndoreLineAfterPurge(batchSignalEngine);
        adminMvc.perform(post(RecipeM67TestSupport.backtestPath(recipe.versionId(), batchId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveExecutionMode").value("SHADOW"));
        assertThat(RecipeM63TestSupport.countExecLogs(jdbc, batchUuid)).isEqualTo(execAfterLive);
    }

    private static int resolveProsysSimulationNamespace(OpcUaClient client) throws Exception {
        String[] namespaces = client.getNamespaceTable().toArray();
        for (int i = 0; i < namespaces.length; i++) {
            if (namespaces[i].contains("prosysopc.com/OPCUA/SimulationNodes")) {
                return i;
            }
        }
        return 3;
    }

    private static boolean prosysAcceptingTcp() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 53530), 1_000);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    private static String prosysShadowRuleBody() {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "prosys-shadow",
                  "name": "Prosys shadow",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 0.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
    }

    private static String shadowRuleBody() {
        return """
                {
                  "phaseId": "__PHASE_ID__",
                  "ruleKey": "signoff-shadow",
                  "name": "Signoff shadow",
                  "priority": 10,
                  "executionMode": "SHADOW",
                  "condition": {
                    "type": "PREDICATE",
                    "metric": "VALUE",
                    "tagCode": "REACTOR_TEMP_C",
                    "operator": "GT",
                    "threshold": 52.0
                  },
                  "action": {},
                  "dwellSeconds": 0,
                  "cooldownSeconds": 0,
                  "ownerActorId": "admin@factory.com",
                  "enabled": true
                }
                """;
    }
}
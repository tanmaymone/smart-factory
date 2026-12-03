package com.factory.central.recipe;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.ActorRepository;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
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
@Tag("SF-M62")
class BatchSignalApiAndSseIT extends RecipeM61TestSupport {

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

    private MockMvc viewerMvc;
    private MockMvc operatorMvc;
    private MockMvc adminMvc;
    private MockMvc admin2Mvc;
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
        seedOnlineEdge(edgeHealthCache, "INDORE");
        viewerMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "viewer-m62@factory.com",
                        ActorRole.VIEWER,
                        "viewer-m62"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m62@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m62"));
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m62@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m62"));
        versionId = createApprovedVersion();
    }

    @Test
    void pausedBatchReturnsInactiveLiveTracking() throws Exception {
        String batchId = startBatch("B-M62-PAUSE");
        operatorMvc.perform(post("/api/batches/" + batchId + "/pause").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        viewerMvc.perform(get("/api/batches/" + batchId + "/signals/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liveTrackingActive").value(false))
                .andExpect(jsonPath("$.signals").isArray())
                .andExpect(jsonPath("$.signals").isEmpty());
    }

    @Test
    void blankTagCodeQueryIsRejected() throws Exception {
        String batchId = startBatch("B-M62-BLANK");
        viewerMvc.perform(get("/api/batches/" + batchId + "/signals/live").param("tagCode", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void warmedRunningBatchExposesValidDerivativeReadout() throws Exception {
        String batchId = startBatch("B-M62-LIVE");
        String ingest = liveRampIngestPayload();
        adminMvc.perform(post("/api/telemetry/ingest").contentType(MediaType.APPLICATION_JSON).content(ingest))
                .andExpect(status().isAccepted());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                viewerMvc.perform(get("/api/batches/" + batchId + "/signals/live"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.liveTrackingActive").value(true))
                        .andExpect(jsonPath("$.signals[0].tagCode").value("REACTOR_TEMP_C"))
                        .andExpect(jsonPath("$.signals[0].status").value("VALID"))
                        .andExpect(jsonPath("$.signals[0].valid").value(true)));
    }

    @Test
    void approveResponseIncludesSignalWarningsArray() throws Exception {
        admin2Mvc.perform(get("/api/recipes/versions/" + versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signalWarnings").isArray());
    }

    private String startBatch(String code) throws Exception {
        MvcResult created = operatorMvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","recipeVersionId":"%s",
                                  "batchCode":"%s","startImmediately":true
                                }
                                """
                                        .formatted(versionId, code)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
    }

    private String liveRampIngestPayload() {
        Instant base = Instant.now().minusSeconds(10);
        return """
                {
                  "siteId":"INDORE","lineId":"LINE-01",
                  "timestamp":"%s",
                  "readings":[
                    {"tagCode":"REACTOR_TEMP_C","value":20.0,"quality":"GOOD","sourceTimestamp":"%s"},
                    {"tagCode":"REACTOR_TEMP_C","value":20.5,"quality":"GOOD","sourceTimestamp":"%s"},
                    {"tagCode":"REACTOR_TEMP_C","value":21.0,"quality":"GOOD","sourceTimestamp":"%s"},
                    {"tagCode":"REACTOR_TEMP_C","value":21.5,"quality":"GOOD","sourceTimestamp":"%s"},
                    {"tagCode":"REACTOR_TEMP_C","value":22.0,"quality":"GOOD","sourceTimestamp":"%s"}
                  ]
                }
                """
                .formatted(
                        base,
                        base,
                        base.plusSeconds(2),
                        base.plusSeconds(4),
                        base.plusSeconds(6),
                        base.plusSeconds(8));
    }

    private String createApprovedVersion() throws Exception {
        MvcResult recipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M62-SIG","name":"Signal Recipe"}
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
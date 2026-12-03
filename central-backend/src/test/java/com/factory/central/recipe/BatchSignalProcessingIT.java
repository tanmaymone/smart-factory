package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.recipe.signal.BatchSignalMetricWriter;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class BatchSignalProcessingIT extends RecipeM61TestSupport {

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
    @Autowired private BatchSignalMetricWriter metricWriter;
    @Autowired private EdgeHealthCache edgeHealthCache;

    private MockMvc adminMvc;
    private MockMvc operatorMvc;
    private MockMvc admin2Mvc;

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
                        "admin2-m62p@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m62p"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m62p@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m62p"));
    }

    @Test
    void validSamplesPersistToBatchSignalMetrics() throws Exception {
        String versionId = createApprovedVersion();
        String batchId = startBatch(versionId, "B-M62-PERSIST");
        Instant base = Instant.now().minusSeconds(10);
        String ingest =
                """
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
        adminMvc.perform(post("/api/telemetry/ingest").contentType(MediaType.APPLICATION_JSON).content(ingest))
                .andExpect(status().isAccepted());

        metricWriter.flushNow();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM batch_signal_metrics WHERE batch_run_id = CAST(? AS uuid)",
                    Integer.class,
                    batchId);
            assertThat(count).isGreaterThan(0);
        });
    }

    private String startBatch(String versionId, String code) throws Exception {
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

    private String createApprovedVersion() throws Exception {
        MvcResult recipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"M62-PERSIST","name":"Signal Recipe"}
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
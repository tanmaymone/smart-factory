package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.stream.TelemetryStreamHub;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M6R")
class RecipeSignalLiveApiIT extends RecipeM61TestSupport {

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
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private EdgeHealthCache edgeHealthCache;
    @Autowired private TelemetryStreamHub streamHub;

    private MockMvc supervisorMvc;
    private MockMvc adminMvc;
    private MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        supervisorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-sig@factory.com", ActorRole.SUPERVISOR, "sup-sig"));
        admin2Mvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "adm-sig@factory.com", ActorRole.ONBOARDING_ADMIN, "adm-sig"));
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
    }

    @Test
    void liveSignalsAreScoped() throws Exception {
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "SIG-LIVE");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        RecipeM6RSupport.saveDraft(supervisorMvc, versionId);
        RecipeM6RSupport.approve(admin2Mvc, versionId);
        RecipeM6RSupport.setLive(supervisorMvc, recipe.get("id").asText(), true);
        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/telemetry/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RecipeM6RSupport.ingestBody("REACTOR_TEMP_C", 81.0, Instant.now())))
                .andExpect(status().isAccepted());
        adminMvc.perform(get("/api/recipes/signals/live").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteId").value("INDORE"))
                .andExpect(jsonPath("$.lineId").value("LINE-01"));
        adminMvc.perform(get("/api/recipes/signals/live").param("siteId", "INDORE").param("lineId", "LINE-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signals").isEmpty());
    }

    @Test
    void recipeEventUsesSameSseHub() {
        assertThat(streamHub).isInstanceOf(com.factory.central.stream.RecipeStreamSink.class);
        assertThat(streamHub).isNotNull();
    }

    @Test
    void noSecondStreamContract() throws Exception {
        adminMvc.perform(get("/api/stream/telemetry").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        adminMvc.perform(get("/api/stream/recipes")).andExpect(status().isNotFound());
    }

    @Test
    void deadbandWarningOnVersionGet() throws Exception {
        jdbc.update("UPDATE tag_mappings SET deadband = 5.0, min_value = 0, max_value = 10 WHERE tag_code = 'REACTOR_TEMP_C' AND site_id = 'INDORE' AND line_id = 'LINE-01'");
        JsonNode recipe = RecipeM6RSupport.createRecipe(supervisorMvc, objectMapper, "SIG-DB");
        String versionId = RecipeM6RSupport.firstVersionId(recipe);
        supervisorMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":{"type":"PREDICATE","metric":"D1","tagCode":"REACTOR_TEMP_C","operator":"GT","threshold":0.1,"minR2":0.7},
                                 "action":{"targetTagCode":"VALVE_101_POS","targetValue":35.0}}
                                """))
                .andExpect(status().isOk());
        adminMvc.perform(get("/api/recipes/versions/" + versionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signalWarnings[0].code").value("DEADBAND_WINDOW_COARSE"));
        jdbc.update("UPDATE tag_mappings SET deadband = 0.2, min_value = NULL, max_value = NULL WHERE tag_code = 'REACTOR_TEMP_C' AND site_id = 'INDORE' AND line_id = 'LINE-01'");
    }
}

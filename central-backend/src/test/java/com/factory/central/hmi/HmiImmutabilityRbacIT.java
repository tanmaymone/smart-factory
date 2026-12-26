package com.factory.central.hmi;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.postgresql.util.PSQLException;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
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
@Tag("SF-M71")
class HmiImmutabilityRbacIT extends HmiM71TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerHmiProperties(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc adminMvc;
    private MockMvc supervisorMvc;
    private MockMvc viewerMvc;
    private String screenId;
    private String versionId;

    @BeforeEach
    void setUp() throws Exception {
        purgeHmiData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        setTagLifecycle(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", RegistryLifecycle.ACTIVE);
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        Cookie sup = seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-m71@factory.com", ActorRole.SUPERVISOR, "sup-m71");
        supervisorMvc = mvc(ctx, sup);
        Cookie viewer = seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "view-m71@factory.com", ActorRole.VIEWER, "view-m71");
        viewerMvc = mvc(ctx, viewer);

        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"RBAC","name":"R","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();
        MvcResult draft = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"canvasWidth":800,"canvasHeight":600,"elements":[
                                  {"type":"STATIC_TEXT_BOX","id":"t","x":0,"y":0,"width":80,"height":20,"z":0,
                                   "click":{"type":"NONE"},"rules":[],"text":"Hi"}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        versionId = objectMapper.readTree(draft.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());
    }

    @Test
    @Tag("SF-M71-03")
    void immutabilityRbacAndCrossScreenBinding() throws Exception {
        viewerMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[]}
                                """))
                .andExpect(status().isForbidden());

        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_IMMUTABLE"));

        springMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .header(AuthTestSupport.LEGACY_SETUP_HEADER, "x")
                        .header(AuthTestSupport.LEGACY_ACTOR_HEADER, "x"))
                .andExpect(status().isUnauthorized());

        supervisorMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isForbidden());

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + versionId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_IMMUTABLE"));

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE hmi_screen_version SET elements_jsonb = '[]'::jsonb WHERE id = ?::uuid",
                        versionId))
                .hasCauseInstanceOf(PSQLException.class);

        MvcResult otherScreen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"OTHER","name":"O","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String otherScreenId =
                objectMapper.readTree(otherScreen.getResponse().getContentAsString()).get("id").asText();

        supervisorMvc.perform(get("/api/hmi/screens/" + otherScreenId + "/versions/" + versionId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_NOT_FOUND"));

        MvcResult otherDraft = adminMvc.perform(post("/api/hmi/screens/" + otherScreenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"canvasWidth":800,"canvasHeight":600,"elements":[
                                  {"type":"STATIC_TEXT_BOX","id":"t","x":0,"y":0,"width":80,"height":20,"z":0,
                                   "click":{"type":"NONE"},"rules":[],"text":"Hi"}]}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String otherVersionId =
                objectMapper.readTree(otherDraft.getResponse().getContentAsString()).get("id").asText();

        supervisorMvc.perform(put("/api/hmi/screens/" + otherScreenId + "/versions/" + otherVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[
                                  {"type":"STATIC_TEXT_BOX","id":"t","x":0,"y":0,"width":80,"height":20,"z":0,
                                   "click":{"type":"NONE"},"rules":[],"text":"Updated"}]}
                                """))
                .andExpect(status().isOk());

        adminMvc.perform(put("/api/hmi/screens/" + otherScreenId + "/versions/" + otherVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_CONFLICT"));
    }
}
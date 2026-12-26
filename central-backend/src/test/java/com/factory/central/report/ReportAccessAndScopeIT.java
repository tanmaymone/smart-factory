package com.factory.central.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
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
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-RPT-RBAC")
class ReportAccessAndScopeIT extends ReportRptTestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;
    @Container static final GenericContainer<?> minio = minio();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerReportProperties(registry, minio);
    }

    @Autowired MockMvc springMvc;
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcTemplate jdbc;
    @Autowired LineRepository lineRepository;
    @Autowired ActorRepository actorRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ObjectMapper objectMapper;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeReportData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        Cookie viewerCookie = seedAndLogin(
                springMvc, ctx, actorRepository, passwordEncoder, "view-rpt@factory.com", ActorRole.VIEWER, "view-rpt");
        viewerMvc = mvc(ctx, viewerCookie);
    }

    @Test
    void viewerCannotMutateBranding() throws Exception {
        viewerMvc
                .perform(put("/api/report/branding/INDORE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plantDisplayName\":\"X\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void viewerCanReadBranding() throws Exception {
        viewerMvc
                .perform(get("/api/report/branding").param("siteId", "INDORE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteId").value("INDORE"));
    }

    @Test
    void unknownLineReturnsNotFoundOnDraftCreate() throws Exception {
        adminMvc.perform(post("/api/report/formats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-UNKNOWN","reportScope":"REGISTERED_ONLY"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPORT_LINE_NOT_FOUND"));
    }

    @Test
    void legacyReportScopesRejectedOnFormatCreate() throws Exception {
        adminMvc.perform(post("/api/report/formats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","reportScope":"COMBINED"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORT_SCOPE_MISMATCH"));
    }
}
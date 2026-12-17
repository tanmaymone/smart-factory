package com.factory.central.shiftreport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.ObjectMapper;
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

@SpringBootTest(properties = {"app.recipe.demo-seed-enabled=true"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-SR")
@Tag("SF-SR-04")
class ShiftReportRbacIT extends ShiftReportTestSupport {

    @Container
    static final PostgreSQLContainer<?> postgres = POSTGRES;

    @Container
    static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBase(registry);
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext ctx;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private LineRepository lineRepository;

    @Autowired
    private EdgeHealthCache edgeHealthCache;

    @Autowired
    private ActorRepository actors;

    @Autowired
    private PasswordEncoder encoder;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;

    @BeforeEach
    void setUp() throws Exception {
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnline(edgeHealthCache, "INDORE");
        adminMvc = adminMvc(springMvc, ctx);
        AuthTestSupport.seedActor(actors, encoder, "viewer-sr@factory.com", "Viewer", ActorRole.VIEWER, "viewer-sr");
        var viewerCookie = AuthTestSupport.login(springMvc, "viewer-sr@factory.com", "viewer-sr");
        viewerMvc = AuthTestSupport.secureMvc(ctx, viewerCookie);
    }

    @Test
    void viewerCannotCreateSchedule() throws Exception {
        viewerMvc.perform(
                        post("/api/shift-reports/schedules")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "siteId":"INDORE",
                                          "lineId":"LINE-01",
                                          "name":"X",
                                          "localStart":"06:00:00",
                                          "localEnd":"14:00:00",
                                          "weekdayMask":127,
                                          "enabled":true
                                        }
                                        """))
                .andExpect(status().isForbidden());
    }

    @Test
    void manualRunRejectsZeroRecipients() throws Exception {
        String scheduleId = createSchedule(adminMvc, objectMapper, "INDORE", "LINE-01");
        adminMvc.perform(
                        post("/api/shift-reports/schedules/" + scheduleId + "/runs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SHIFT_NO_ENABLED_RECIPIENTS"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_report_run", Long.class)).isZero();
    }

    @Test
    void draftLineRejectsScheduleCreate() throws Exception {
        var line = lineRepository.findById(new com.factory.central.registry.LineId("INDORE", "LINE-01")).orElseThrow();
        line.apply(line.getName(), RegistryLifecycle.DRAFT);
        lineRepository.save(line);
        adminMvc.perform(
                        post("/api/shift-reports/schedules")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "siteId":"INDORE",
                                          "lineId":"LINE-01",
                                          "name":"Draft",
                                          "localStart":"06:00:00",
                                          "localEnd":"14:00:00",
                                          "weekdayMask":127,
                                          "enabled":true
                                        }
                                        """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SHIFT_SCOPE_NOT_LIVE"));
    }

    @Test
    void deliveryTableIsAppendOnly() {
        java.util.UUID id = java.util.UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO shift_report_delivery
                  (id, run_id, attempt_no, recipient_email, outcome, attempted_at)
                VALUES (?, ?, 1, 't@t.local', 'SMTP_FAILED', NOW())
                """,
                id,
                id);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM shift_report_delivery WHERE id = ?", id))
                .hasMessageContaining("55000");
    }
}
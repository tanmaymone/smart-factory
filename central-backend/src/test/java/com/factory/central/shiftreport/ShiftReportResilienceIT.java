package com.factory.central.shiftreport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        properties = {
            "app.recipe.demo-seed-enabled=true",
            "app.shiftreport.llm.enabled=false"
        })
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-SR")
@Tag("SF-SR-03")
class ShiftReportResilienceIT extends ShiftReportTestSupport {

    @Container
    static final PostgreSQLContainer<?> postgres = POSTGRES;

    @Container
    static final GenericContainer<?> mosquitto = MOSQUITTO;

    @RegisterExtension
    static final GreenMailExtension greenMail = greenMail();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBase(registry);
        registry.add("app.shiftreport.llm.enabled", () -> "false");
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext ctx;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LineRepository lineRepository;

    @Autowired
    private EdgeHealthCache edgeHealthCache;

    @Autowired
    private HikariDataSource hikari;

    private MockMvc adminMvc;

    @BeforeEach
    void setUp() throws Exception {
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnline(edgeHealthCache, "INDORE");
        adminMvc = adminMvc(springMvc, ctx);
    }

    @Test
    void llmSkippedStillSendsFactualEmail() throws Exception {
        String scheduleId = createSchedule(adminMvc, objectMapper, "INDORE", "LINE-01");
        addRecipient(adminMvc, scheduleId, "facts@test.local");
        adminMvc.perform(
                        post("/api/shift-reports/schedules/" + scheduleId + "/runs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiStatus").value("SKIPPED"))
                .andExpect(jsonPath("$.status").value("SENT"));
        assertThat(greenMail.getReceivedMessages()).hasSize(1);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(hikari.getHikariPoolMXBean().getActiveConnections()).isZero();
    }
}
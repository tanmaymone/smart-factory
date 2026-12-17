package com.factory.central.shiftreport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.recipe.demo-seed-enabled=true"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-SR")
@Tag("SF-SR-02")
class ShiftReportIdempotencyIT extends ShiftReportTestSupport {

    @Container
    static final PostgreSQLContainer<?> postgres = POSTGRES;

    @Container
    static final GenericContainer<?> mosquitto = MOSQUITTO;

    @RegisterExtension
    static final GreenMailExtension greenMail = greenMail();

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

    private MockMvc adminMvc;
    private String scheduleId;
    @BeforeEach
    void setUp() throws Exception {
        LLM_RESPONSE.set(ShiftReportTestSupport::validLlmJson);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnline(edgeHealthCache, "INDORE");
        adminMvc = adminMvc(springMvc, ctx);
        scheduleId = createSchedule(adminMvc, objectMapper, "INDORE", "LINE-01");
        addRecipient(adminMvc, scheduleId, "dup@test.local");
    }

    @Test
    void concurrentManualRunsYieldSingleDelivery() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        Runnable task = () -> {
            try {
                start.await();
                ResultActions actions = adminMvc.perform(
                        post("/api/shift-reports/schedules/" + scheduleId + "/runs")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"));
                int status = actions.andReturn().getResponse().getStatus();
                if (status == 201) {
                    created.incrementAndGet();
                } else if (status == 409) {
                    conflict.incrementAndGet();
                }
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        };
        Thread t1 = new Thread(task);
        Thread t2 = new Thread(task);
        t1.start();
        t2.start();
        start.countDown();
        t1.join();
        t2.join();
        assertThat(created.get() + conflict.get()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_report_run", Long.class)).isEqualTo(1L);
        assertThat(greenMail.getReceivedMessages().length).isLessThanOrEqualTo(1);
        if (created.get() == 1) {
            adminMvc.perform(
                            post("/api/shift-reports/schedules/" + scheduleId + "/runs")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SHIFT_WINDOW_ALREADY_CLAIMED"));
        }
    }
}
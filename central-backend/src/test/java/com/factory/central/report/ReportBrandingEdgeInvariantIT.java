package com.factory.central.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
@Tag("SF-RPT-BRAND")
class ReportBrandingEdgeInvariantIT extends ReportRptTestSupport {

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

    @BeforeEach
    void setUp() {
        purgeReportData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
    }

    @Test
    void missingBrandingFallsBackToSiteName() throws Exception {
        mvc(ctx, AuthTestSupport.adminSession(springMvc))
                .perform(get("/api/report/branding").param("siteId", "INDORE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoPresent").value(false))
                .andExpect(jsonPath("$.plantName").isNotEmpty());
    }
}
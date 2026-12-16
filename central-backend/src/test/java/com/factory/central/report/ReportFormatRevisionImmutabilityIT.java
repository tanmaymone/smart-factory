package com.factory.central.report;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.postgresql.util.PSQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
@Tag("SF-RPT-REV")
class ReportFormatRevisionImmutabilityIT extends ReportRptTestSupport {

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
    @Autowired ObjectMapper objectMapper;

    private MockMvc adminMvc;
    private String formatId;
    private String versionId;
    private String areaId;

    @BeforeEach
    void setUp() throws Exception {
        purgeReportData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        MvcResult area = adminMvc.perform(post("/api/logbook/admin/areas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","name":"Packaging"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        areaId = objectMapper.readTree(area.getResponse().getContentAsString()).get("id").asText();
        MvcResult draft = adminMvc.perform(post("/api/report/formats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"COMBINED"}
                                """
                                        .formatted(areaId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(draft.getResponse().getContentAsString());
        formatId = body.get("formatId").asText();
        versionId = body.get("id").asText();
    }

    @Test
    void publishArchiveAndDraftFrom() throws Exception {
        adminMvc.perform(put("/api/report/formats/%s/versions/%s".formatted(formatId, versionId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedDraftRevision":1,"docNo":"LB-AREA-01","effectiveDate":"2026-12-01",
                                "captionTemplate":"{areaName} — {reportScopeLabel}",
                                "formatConfig":{"schemaVersion":1,"showLogo":true,"showPlantName":true,"showAreaName":true,
                                "defaultReportScope":"COMBINED","defaultInterval":"AUTO","aggregationMode":"LAST_IN_BUCKET",
                                "combinedLayout":"SECTIONS","page":{"orientation":"LANDSCAPE","paper":"A4"},
                                "footerNote":"","columns":[]}}
                                """))
                .andExpect(status().isOk());
        adminMvc.perform(post("/api/report/formats/%s/versions/%s/publish".formatted(formatId, versionId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedDraftRevision":2,"docNo":"LB-AREA-01","effectiveDate":"2026-12-01"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.revNo").value(1))
                .andExpect(jsonPath("$.configHash").isNotEmpty());

        adminMvc.perform(put("/api/report/formats/%s/versions/%s".formatted(formatId, versionId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedDraftRevision":2,"docNo":"LB-AREA-01","effectiveDate":"2026-12-01",
                                "captionTemplate":"{areaName} — {reportScopeLabel}",
                                "formatConfig":{"schemaVersion":1,"showLogo":true,"showPlantName":true,"showAreaName":true,
                                "defaultReportScope":"COMBINED","defaultInterval":"AUTO","aggregationMode":"LAST_IN_BUCKET",
                                "combinedLayout":"SECTIONS","page":{"orientation":"LANDSCAPE","paper":"A4"},
                                "footerNote":"","columns":[]}}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_VERSION_IMMUTABLE"));

        assertThatThrownBy(() -> jdbc.update("UPDATE report_format_version SET doc_no = 'X' WHERE id = CAST(? AS uuid)", versionId))
                .hasCauseInstanceOf(PSQLException.class);

        MvcResult fork = adminMvc.perform(
                        post("/api/report/formats/%s/versions/%s/draft-from".formatted(formatId, versionId)))
                .andExpect(status().isCreated())
                .andReturn();
        adminMvc.perform(post("/api/report/formats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"COMBINED"}
                                """
                                        .formatted(areaId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_DRAFT_EXISTS"));
        String draft2 = objectMapper.readTree(fork.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/report/formats/%s/versions/%s/publish".formatted(formatId, draft2))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedDraftRevision":1,"docNo":"LB-AREA-02","effectiveDate":"2026-12-02"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revNo").value(2));
    }
}
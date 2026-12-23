package com.factory.central.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
@Tag("SF-RPT-FIDELITY")
class AreaReportFidelityIT extends ReportRptTestSupport {

  private static final String SITE = "INDORE";
  private static final String LINE = "LINE-01";
  private static final String TAG = "REACTOR_TEMP_C";
  private static final String DOC = "LB-FID-01";
  private static final String EFF = "2026-06-15";
  private static final String PLANT = "Fidelity Plant";
  private static final Instant WINDOW_FROM = Instant.parse("2026-06-10T00:00:00Z");
  private static final Instant WINDOW_TO = Instant.parse("2026-06-10T02:00:00Z");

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
  private String lineDisplayName = "Reactor Line 1";
  private long telemetryBefore;

  @BeforeEach
  void setUp() throws Exception {
    purgeReportData(jdbc);
    ensureReportMinioBucket(minio);
    activateLine(lineRepository, SITE, LINE);
    setTagLifecycle(jdbc, SITE, LINE, TAG, RegistryLifecycle.ACTIVE);
    jdbc.update(
        "DELETE FROM telemetry_history WHERE site_id = ? AND line_id = ? AND tag_code = ?",
        SITE,
        LINE,
        TAG);
    adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));

    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(5, ChronoUnit.MINUTES), 10.0, "GOOD");
    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(30, ChronoUnit.MINUTES), 11.0, "BAD");
    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(45, ChronoUnit.MINUTES), 12.0, "GOOD");

    adminMvc
        .perform(
            put("/api/report/branding/" + SITE)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plantDisplayName\":\"" + PLANT + "\"}"))
        .andExpect(status().isOk());
    adminMvc
        .perform(
            multipart("/api/report/branding/" + SITE + "/logo")
                .file(new MockMultipartFile("file", "logo.png", "image/png", validTinyPng())))
        .andExpect(status().isOk());

    publishRegisteredFormat();

    telemetryBefore = telemetryCount(jdbc);
  }

  @Test
  void sfRptFidelityMatrix() throws Exception {
    byte[] regCsv1m =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"1m","format":"CSV"}
            """
                .formatted(WINDOW_FROM, WINDOW_TO));
    String regText = stripBom(new String(regCsv1m, StandardCharsets.UTF_8));
    assertThat(regText).contains("Doc No," + DOC);
    assertThat(regText).contains("Rev. No,1");
    assertThat(regText).contains("Eff. Date," + EFF);
    assertThat(regText).contains("Plant," + PLANT);
    assertThat(regText)
        .contains("Report Caption," + lineDisplayName + " — Registered Tags");
    assertThat(regText).contains("BAD");
    int buckets1m = countBucketRows(regText);
    assertThat(buckets1m).isEqualTo(120);
    assertThat(buckets1m).isLessThanOrEqualTo(1000);

    byte[] regCsvAuto =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"AUTO","format":"CSV"}
            """
                .formatted(WINDOW_FROM, WINDOW_TO));
    assertThat(countBucketRows(stripBom(new String(regCsvAuto, StandardCharsets.UTF_8)))).isEqualTo(120);

    byte[] regXlsx =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"1m","format":"XLSX"}
            """
                .formatted(WINDOW_FROM, WINDOW_TO));
    try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(regXlsx))) {
      var sheet = workbook.getSheetAt(0);
      assertThat(sheet.getSheetName()).isEqualTo("Report");
      assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Doc No: " + DOC);
    }

    byte[] pdf =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"1m","format":"PDF"}
            """
                .formatted(WINDOW_FROM, WINDOW_TO));
    String pdfText = extractPdfText(pdf);
    assertThat(pdfText).contains("Doc No");
    assertThat(pdfText).contains("Rev. No");
    assertThat(pdfText).contains(PLANT);

    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"1m"}
                    """
                        .formatted(WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reportCaption").isNotEmpty());

    adminMvc
        .perform(
            post("/api/report/area-reports/download")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"MANUAL_ONLY",
                     "from":"%s","to":"%s","format":"CSV"}
                    """
                        .formatted(WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("REPORT_SCOPE_MISMATCH"));

    adminMvc
        .perform(
            post("/api/report/area-reports/download")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"COMBINED",
                     "from":"%s","to":"%s","format":"CSV"}
                    """
                        .formatted(WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("REPORT_SCOPE_MISMATCH"));

    Instant from91 = Instant.now().minus(91, ChronoUnit.DAYS);
    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"AUTO"}
                    """
                        .formatted(from91, Instant.now())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.warnings[0].code").value("TELEMETRY_BEYOND_RETENTION"));

    assertThat(telemetryCount(jdbc)).isEqualTo(telemetryBefore);
  }

  @Test
  void publishedFormatConfigRetainsLegacyJsonKeys() {
    String json =
        jdbc.queryForObject(
            """
            SELECT format_config_jsonb::text FROM report_format_version
             WHERE status = 'PUBLISHED' LIMIT 1
            """,
            String.class);
    assertThat(json).contains("combinedLayout");
  }

  @Test
  void registeredDownloadWithEmptyTagColumnsSucceeds() throws Exception {
    String formatId = jdbc.queryForObject(
        """
        SELECT f.id::text FROM report_format f
         WHERE f.site_id = ? AND f.line_id = ? AND f.report_scope = 'REGISTERED_ONLY'
        """,
        String.class,
        SITE,
        LINE);
    String versionId =
        jdbc.queryForObject(
            "SELECT id::text FROM report_format_version WHERE format_id = CAST(? AS uuid) AND status = 'PUBLISHED'",
            String.class,
            formatId);
    adminMvc
        .perform(
            post("/api/report/formats/%s/versions/%s/draft-from".formatted(formatId, versionId)))
        .andExpect(status().isCreated());
    String draftId =
        jdbc.queryForObject(
            "SELECT id::text FROM report_format_version WHERE format_id = CAST(? AS uuid) AND status = 'DRAFT'",
            String.class,
            formatId);
    adminMvc
        .perform(
            put("/api/report/formats/%s/versions/%s".formatted(formatId, draftId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedDraftRevision":1,"docNo":"LB-REG-EMPTY","effectiveDate":"2026-06-15",
                     "captionTemplate":"{areaName} — {reportScopeLabel}",
                     "formatConfig":{"schemaVersion":1,"showLogo":true,"showPlantName":true,"showAreaName":true,
                     "defaultReportScope":"REGISTERED_ONLY","defaultInterval":"AUTO","aggregationMode":"LAST_IN_BUCKET",
                     "combinedLayout":"SECTIONS","page":{"orientation":"LANDSCAPE","paper":"A4"},
                     "footerNote":"","columns":[]}}
                    """))
        .andExpect(status().isOk());
    adminMvc
        .perform(
            post("/api/report/formats/%s/versions/%s/publish".formatted(formatId, draftId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedDraftRevision":2,"docNo":"LB-REG-EMPTY","effectiveDate":"2026-06-15"}
                    """))
        .andExpect(status().isOk());

    adminMvc
        .perform(
            post("/api/report/area-reports/download")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"1m","format":"CSV"}
                    """
                        .formatted(WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isOk());
  }

  @Test
  void brandingLogoMultipartLimitReturns413() throws Exception {
    byte[] huge = new byte[12 * 1024 * 1024];
    adminMvc
        .perform(
            multipart("/api/report/branding/" + SITE + "/logo")
                .file(new MockMultipartFile("file", "big.png", "image/png", huge)))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("REPORT_LOGO_TOO_LARGE"));
  }

  private void publishRegisteredFormat() throws Exception {
    MvcResult draft =
        adminMvc
            .perform(
                post("/api/report/formats")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY"}
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode body = objectMapper.readTree(draft.getResponse().getContentAsString());
    String formatId = body.get("formatId").asText();
    String versionId = body.get("id").asText();
    String updateBody =
        objectMapper
            .createObjectNode()
            .put("expectedDraftRevision", 1)
            .put("docNo", DOC)
            .put("effectiveDate", EFF)
            .put("captionTemplate", "{areaName} — {reportScopeLabel}")
            .set("formatConfig", objectMapper.readTree(formatConfigJson()))
            .toString();
    adminMvc
        .perform(
            put("/api/report/formats/%s/versions/%s".formatted(formatId, versionId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody))
        .andExpect(status().isOk());
    adminMvc
        .perform(
            post("/api/report/formats/%s/versions/%s/publish".formatted(formatId, versionId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedDraftRevision":2,"docNo":"%s","effectiveDate":"%s"}
                    """
                        .formatted(DOC, EFF)))
        .andExpect(status().isOk());
  }

  private static String formatConfigJson() {
    return """
        {"schemaVersion":1,"showLogo":true,"showPlantName":true,"showAreaName":true,
         "defaultReportScope":"REGISTERED_ONLY","defaultInterval":"AUTO","aggregationMode":"LAST_IN_BUCKET",
         "combinedLayout":"SECTIONS","page":{"orientation":"LANDSCAPE","paper":"A4"},
         "footerNote":"","columns":[{"source":"REGISTERED","tagCode":"REACTOR_TEMP_C","label":"Reactor temp","visible":true,"order":0}]}
        """;
  }

  private byte[] download(String jsonBody) throws Exception {
    MvcResult result =
        adminMvc
            .perform(
                post("/api/report/area-reports/download")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(jsonBody))
            .andExpect(status().isOk())
            .andReturn();
    return result.getResponse().getContentAsByteArray();
  }

  private static String stripBom(String text) {
    return text.startsWith("\uFEFF") ? text.substring(1) : text;
  }

  private static int countBucketRows(String csv) {
    int count = 0;
    boolean inBuckets = false;
    for (String line : csv.split("\n")) {
      if (line.startsWith("bucketStart") && line.contains("quality")) {
        inBuckets = true;
        continue;
      }
      if (inBuckets && !line.isBlank() && !line.startsWith("bucketStart")) {
        if (line.matches("^[0-9T:\\-+Z]+,.*")) {
          count++;
        }
      }
    }
    return count;
  }

  private static String extractPdfText(byte[] pdf) throws IOException {
    PdfReader reader = new PdfReader(pdf);
    try {
      PdfTextExtractor extractor = new PdfTextExtractor(reader);
      StringBuilder text = new StringBuilder();
      for (int page = 1; page <= reader.getNumberOfPages(); page++) {
        text.append(extractor.getTextFromPage(page));
      }
      return text.toString();
    } finally {
      reader.close();
    }
  }
}
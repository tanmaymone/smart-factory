package com.factory.central.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.f4b6a3.uuid.UuidCreator;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
  @Autowired ActorRepository actorRepository;
  @Autowired PasswordEncoder passwordEncoder;

  private MockMvc adminMvc;
  private MockMvc operatorMvc;
  private String areaId;
  private String areaName = "Fidelity";
  private UUID equipId;
  private UUID paramId;
  private UUID readingCatalog;
  private UUID readingCmd;
  private UUID readingAdhoc;
  private UUID readingDeleted;
  private long telemetryBefore;
  private long manualBefore;

  @BeforeEach
  void setUp() throws Exception {
    purgeReportData(jdbc);
    purgeFidelityLogbookFixture(jdbc, SITE, LINE);
    ensureReportMinioBucket(minio);
    activateLine(lineRepository, SITE, LINE);
    setTagLifecycle(jdbc, SITE, LINE, TAG, RegistryLifecycle.ACTIVE);
    adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
    AuthTestSupport.seedActor(
        actorRepository, passwordEncoder, "op-fid@factory.com", "Op", ActorRole.OPERATOR, "op-fid");
    operatorMvc = mvc(ctx, AuthTestSupport.login(springMvc, "op-fid@factory.com", "op-fid"));

    MvcResult area =
        adminMvc
            .perform(
                post("/api/logbook/admin/areas")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"siteId":"INDORE","lineId":"LINE-01","name":"Fidelity"}
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    areaId = objectMapper.readTree(area.getResponse().getContentAsString()).get("id").asText();

    var sheet =
        CatalogXlsxTestSupport.multipart(
            Collections.singletonList(new String[] {"FID-EQ", "Fidelity", "Temp", "C", "-50", "200"}));
    adminMvc
        .perform(
            multipart("/api/logbook/admin/catalog/import")
                .file(sheet)
                .param("siteId", SITE)
                .param("lineId", LINE))
        .andExpect(status().isOk());

    equipId = equipmentId("FID-EQ");
    paramId = parameterId(equipId, "Temp");
    jdbc.update(
        """
        UPDATE logbook_parameter lp SET linked_tag_id = tm.id
          FROM logbook_equipment e, tag_mappings tm
         WHERE lp.equipment_id = e.id AND e.business_id = 'FID-EQ'
           AND tm.site_id = ? AND tm.line_id = ? AND tm.tag_code = ?
        """,
        SITE,
        LINE,
        TAG);

    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(5, ChronoUnit.MINUTES), 10.0, "GOOD");
    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(30, ChronoUnit.MINUTES), 11.0, "BAD");
    insertTelemetry(jdbc, SITE, LINE, TAG, WINDOW_FROM.plus(45, ChronoUnit.MINUTES), 12.0, "GOOD");

    readingCatalog = UuidCreator.getTimeOrderedEpoch();
    readingCmd = UuidCreator.getTimeOrderedEpoch();
    readingAdhoc = UuidCreator.getTimeOrderedEpoch();
    readingDeleted = UuidCreator.getTimeOrderedEpoch();
    insertReading(
        readingCatalog,
        equipId,
        paramId,
        "42.0",
        42.0d,
        WINDOW_FROM.plus(10, ChronoUnit.MINUTES));
    insertReading(
        readingCmd, equipId, paramId, "=cmd", null, WINDOW_FROM.plus(12, ChronoUnit.MINUTES));
    insertAdhocReading(
        readingAdhoc, equipId, "Field note", "psi", "99", WINDOW_FROM.plus(20, ChronoUnit.MINUTES));
    insertReading(
        readingDeleted,
        equipId,
        paramId,
        "77.0",
        77.0d,
        WINDOW_FROM.plus(15, ChronoUnit.MINUTES));
    String deleteReq = createCorrection(readingDeleted, "DELETE", null, "duplicate");
    adminMvc
        .perform(
            post("/api/logbook/admin/correction-requests/" + deleteReq + "/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reviewNote\":\"ok\"}"))
        .andExpect(status().isOk());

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

    publishScope("MANUAL_ONLY");
    publishScope("REGISTERED_ONLY");
    publishScope("COMBINED");

    telemetryBefore = telemetryCount(jdbc);
    manualBefore = manualReadingCount(jdbc);
  }

  @Test
  void sfRptFidelityMatrix() throws Exception {
    byte[] manualCsv =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"MANUAL_ONLY",
             "from":"%s","to":"%s","format":"CSV"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    String manualText = stripBom(new String(manualCsv, StandardCharsets.UTF_8));
    assertThat(manualText).contains("Doc No," + DOC);
    assertThat(manualText).contains("Rev. No,1");
    assertThat(manualText).contains("Eff. Date," + EFF);
    assertThat(manualText).contains("Plant," + PLANT);
    assertThat(manualText)
        .contains("Logbook Caption," + areaName + " — Manual Logbook");
    assertThat(manualText).contains("Interval,EXACT_EVENTS");
    assertThat(manualText).contains(",MANUAL");
    assertThat(manualText).contains(",AD_HOC");
    assertThat(manualText).contains("'=cmd");
    assertThat(manualText).doesNotContain("77.0");
    assertThat(countManualDataRows(manualText)).isEqualTo(3);

    byte[] manualXlsx =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"MANUAL_ONLY",
             "from":"%s","to":"%s","format":"XLSX"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(manualXlsx))) {
      var sheet = workbook.getSheetAt(0);
      assertThat(sheet.getSheetName()).isEqualTo("Report");
      assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Doc No: " + DOC);
      assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Rev: 1");
      assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Plant: " + PLANT);
    }

    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"MANUAL_ONLY",
                     "from":"%s","to":"%s"}
                    """
                        .formatted(areaId, WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resolvedInterval").value("EXACT_EVENTS"));

    byte[] regCsv1m =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"1m","format":"CSV"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    String regText = stripBom(new String(regCsv1m, StandardCharsets.UTF_8));
    assertThat(regText).contains("BAD");
    int buckets1m = countBucketRows(regText);
    assertThat(buckets1m).isEqualTo(120);
    assertThat(buckets1m).isLessThanOrEqualTo(1000);

    byte[] regCsvAuto =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"AUTO","format":"CSV"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    assertThat(countBucketRows(stripBom(new String(regCsvAuto, StandardCharsets.UTF_8)))).isEqualTo(120);

    byte[] pdf =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
             "from":"%s","to":"%s","interval":"1m","format":"PDF"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    String pdfText = extractPdfText(pdf);
    assertThat(pdfText).contains("Doc No");
    assertThat(pdfText).contains("Rev. No");
    assertThat(pdfText).contains(PLANT);
    assertThat(pdfText).contains("Page 1 of 1");
    assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("/Image");

    byte[] combinedSections =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"COMBINED",
             "from":"%s","to":"%s","interval":"1m","format":"CSV"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    String comb = stripBom(new String(combinedSections, StandardCharsets.UTF_8));
    assertThat(comb).contains("recordedAt,equipment,parameter,value,source");
    assertThat(comb).contains("bucketStart");
    assertThat(comb).contains(",AD_HOC");

    publishCombinedAlignedRev2();
    byte[] aligned =
        download(
            """
            {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"COMBINED",
             "from":"%s","to":"%s","interval":"1m","format":"CSV"}
            """
                .formatted(areaId, WINDOW_FROM, WINDOW_TO));
    String alignedText = stripBom(new String(aligned, StandardCharsets.UTF_8));
    assertThat(alignedText).contains("bucketStart,manualValue");
    assertThat(alignedText).contains("Rev. No,2");
    long manualFilled =
        java.util.Arrays.stream(alignedText.split("\n"))
            .filter(l -> l.startsWith("2026-"))
            .filter(l -> l.endsWith(",99") || l.matches(".*,42\\.0$") || l.contains(",'=cmd"))
            .count();
    long manualBlank =
        java.util.Arrays.stream(alignedText.split("\n"))
            .filter(l -> l.startsWith("2026-"))
            .filter(l -> l.endsWith(","))
            .count();
    assertThat(manualFilled).isGreaterThanOrEqualTo(1);
    assertThat(manualBlank).isGreaterThanOrEqualTo(1);

    Instant from91 = Instant.now().minus(91, ChronoUnit.DAYS);
    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"AUTO"}
                    """
                        .formatted(areaId, from91, Instant.now())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.warnings[0].code").value("TELEMETRY_BEYOND_RETENTION"));

    Instant wideFrom = Instant.now().minus(94, ChronoUnit.DAYS);
    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"AUTO"}
                    """
                        .formatted(areaId, wideFrom, Instant.now())))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("REPORT_RANGE_TOO_WIDE"));

    Instant capFrom = Instant.parse("2026-01-01T00:00:00Z");
    Instant capTo = capFrom.plus(2, ChronoUnit.DAYS);
    adminMvc
        .perform(
            post("/api/report/area-reports/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"1m"}
                    """
                        .formatted(areaId, capFrom, capTo)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("REPORT_BUCKET_CAP_EXCEEDED"));

    assertThat(telemetryCount(jdbc)).isEqualTo(telemetryBefore);
    assertThat(manualReadingCount(jdbc)).isEqualTo(manualBefore);
  }

  @Test
  void registeredDownloadWithEmptyTagColumnsSucceeds() throws Exception {
    String formatId = jdbc.queryForObject(
        """
        SELECT f.id::text FROM report_format f
         WHERE f.area_id = CAST(? AS uuid) AND f.report_scope = 'REGISTERED_ONLY'
        """,
        String.class,
        areaId);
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
                    {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"REGISTERED_ONLY",
                     "from":"%s","to":"%s","interval":"1m","format":"CSV"}
                    """
                        .formatted(areaId, WINDOW_FROM, WINDOW_TO)))
        .andExpect(status().isOk());
  }

  @Test
  void patchRenameAreaWithSiteLineQueryParams() throws Exception {
    MvcResult created =
        adminMvc
            .perform(
                post("/api/logbook/admin/areas")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"siteId":"INDORE","lineId":"LINE-01","name":"PatchProbe"}
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    String probeId =
        objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
  adminMvc
        .perform(
            patch("/api/logbook/admin/areas/" + probeId)
                .param("siteId", SITE)
                .param("lineId", LINE)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"PatchProbe Renamed\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("PatchProbe Renamed"));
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

  private void publishScope(String scope) throws Exception {
    publishScopeInternal(scope, false);
  }

  private void publishScopeInternal(String scope, boolean alignedCombined) throws Exception {
    MvcResult draft =
        adminMvc
            .perform(
                post("/api/report/formats")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"siteId":"INDORE","lineId":"LINE-01","areaId":"%s","reportScope":"%s"}
                        """
                            .formatted(areaId, scope)))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode body = objectMapper.readTree(draft.getResponse().getContentAsString());
    String formatId = body.get("formatId").asText();
    String versionId = body.get("id").asText();
    JsonNode formatConfig = body.get("formatConfig");
    if (alignedCombined) {
      formatConfig = objectMapper.readTree(formatConfigJson("COMBINED_ALIGNED"));
    }
    String updateBody =
        objectMapper
            .createObjectNode()
            .put("expectedDraftRevision", 1)
            .put("docNo", DOC)
            .put("effectiveDate", EFF)
            .put("captionTemplate", "{areaName} — {reportScopeLabel}")
            .set("formatConfig", formatConfig)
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

  private void publishCombinedAlignedRev2() throws Exception {
    String formatId =
        jdbc.queryForObject(
            "SELECT id::text FROM report_format WHERE area_id = CAST(? AS uuid) AND report_scope = 'COMBINED'",
            String.class,
            areaId);
    String publishedId =
        jdbc.queryForObject(
            "SELECT id::text FROM report_format_version WHERE format_id = CAST(? AS uuid) AND status = 'PUBLISHED'",
            String.class,
            formatId);
    MvcResult fork =
        adminMvc
            .perform(
                post("/api/report/formats/%s/versions/%s/draft-from".formatted(formatId, publishedId)))
            .andExpect(status().isCreated())
            .andReturn();
    String draftId =
        objectMapper.readTree(fork.getResponse().getContentAsString()).get("id").asText();
    JsonNode forkBody = objectMapper.readTree(fork.getResponse().getContentAsString());
    ObjectNode alignedConfig = forkBody.get("formatConfig").deepCopy();
    alignedConfig.put("combinedLayout", "ALIGNED_GRID");
    String alignedUpdate =
        objectMapper
            .createObjectNode()
            .put("expectedDraftRevision", 1)
            .put("docNo", DOC)
            .put("effectiveDate", EFF)
            .put("captionTemplate", "{areaName} — {reportScopeLabel}")
            .set("formatConfig", alignedConfig)
            .toString();
    adminMvc
        .perform(
            put("/api/report/formats/%s/versions/%s".formatted(formatId, draftId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(alignedUpdate))
        .andExpect(status().isOk());
    adminMvc
        .perform(
            post("/api/report/formats/%s/versions/%s/publish".formatted(formatId, draftId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedDraftRevision":2,"docNo":"%s","effectiveDate":"%s"}
                    """
                        .formatted(DOC, EFF)))
        .andExpect(status().isOk());
  }

  private static String formatConfigJson(String scope) {
    String interval =
        "MANUAL_ONLY".equals(scope)
            ? "EXACT_EVENTS"
            : "AUTO";
    String layout =
        "COMBINED_ALIGNED".equals(scope) ? "ALIGNED_GRID" : "SECTIONS";
    String reportScope =
        scope.startsWith("COMBINED") ? "COMBINED" : scope;
    return """
        {"schemaVersion":1,"showLogo":true,"showPlantName":true,"showAreaName":true,
         "defaultReportScope":"%s","defaultInterval":"%s","aggregationMode":"LAST_IN_BUCKET",
         "combinedLayout":"%s","page":{"orientation":"LANDSCAPE","paper":"A4"},
         "footerNote":"","columns":[]}
        """
        .formatted(reportScope, interval, layout);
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

  private String createCorrection(UUID readingId, String action, String proposed, String reason)
      throws Exception {
    String body =
        """
        {"readingId":"%s","action":"%s","proposedValueText":%s,"reason":"%s"}
        """
            .formatted(readingId, action, proposed == null ? "null" : "\"" + proposed + "\"", reason);
    MvcResult result =
        operatorMvc
            .perform(
                post("/api/logbook/correction-requests")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
  }

  private UUID equipmentId(String businessId) throws Exception {
    MvcResult list =
        adminMvc
            .perform(get("/api/logbook/admin/equipment").param("siteId", SITE).param("lineId", LINE))
            .andExpect(status().isOk())
            .andReturn();
    for (JsonNode row : objectMapper.readTree(list.getResponse().getContentAsString())) {
      if (businessId.equals(row.get("businessId").asText())) {
        return UUID.fromString(row.get("id").asText());
      }
    }
    throw new IllegalStateException("missing equipment");
  }

  private UUID parameterId(UUID equipmentId, String name) {
    return jdbc.queryForObject(
        "SELECT id FROM logbook_parameter WHERE equipment_id = ? AND name = ?",
        UUID.class,
        equipmentId,
        name);
  }

  private void insertReading(
      UUID id,
      UUID equipmentId,
      UUID parameterId,
      String valueText,
      Double valueNumeric,
      Instant recordedAt) {
    jdbc.update(
        """
        INSERT INTO logbook_reading (
          id, site_id, line_id, equipment_id, parameter_id, value_text, value_numeric,
          recorded_by, recorded_at, idempotency_key)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        id,
        SITE,
        LINE,
        equipmentId,
        parameterId,
        valueText,
        valueNumeric,
        "op-fid@factory.com",
        Timestamp.from(recordedAt),
        id.toString());
  }

  private void insertAdhocReading(
      UUID id,
      UUID equipmentId,
      String adhocName,
      String adhocUnit,
      String valueText,
      Instant recordedAt) {
    jdbc.update(
        """
        INSERT INTO logbook_reading (
          id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
          value_text, recorded_by, recorded_at, idempotency_key)
        VALUES (?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?)
        """,
        id,
        SITE,
        LINE,
        equipmentId,
        adhocName,
        adhocUnit,
        valueText,
        "op-fid@factory.com",
        Timestamp.from(recordedAt),
        "adhoc-" + id);
  }

  private static String stripBom(String text) {
    return text.startsWith("\uFEFF") ? text.substring(1) : text;
  }

  private static int countManualDataRows(String csv) {
    int count = 0;
    boolean inManual = false;
    for (String line : csv.split("\n")) {
      if (line.startsWith("recordedAt,equipment")) {
        inManual = true;
        continue;
      }
      if (inManual && line.startsWith("bucketStart")) {
        break;
      }
      if (inManual && !line.isBlank() && !line.startsWith("recordedAt")) {
        count++;
      }
    }
    return count;
  }

  private static int countBucketRows(String csv) {
    int count = 0;
    boolean inBuckets = false;
    for (String line : csv.split("\n")) {
      if (line.startsWith("bucketStart") && line.contains("quality")) {
        inBuckets = true;
        continue;
      }
      if (inBuckets && line.startsWith("bucketStart,manualValue")) {
        break;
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
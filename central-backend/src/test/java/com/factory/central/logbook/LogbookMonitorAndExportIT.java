package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.LogbookReadingWindowPort;
import com.factory.central.logbook.service.LogbookReadingRetentionGuard;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M55")
class LogbookMonitorAndExportIT {

    private static final String SUPERVISOR_ID = "supervisor-m55@factory.com";
    private static final String SUPERVISOR_PASSWORD = "supervisor-m55";
    private static final String VIEWER_ID = "viewer-m55@factory.com";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @Container
    static GenericContainer<?> mosquitto = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto-test.conf"),
                    "/mosquitto/config/mosquitto.conf");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.logbook.export.page-size", () -> "2");
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private LogbookReadingWindowPort readingWindowPort;
    @Autowired private LogbookReadingRetentionGuard readingRetentionGuard;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private MockMvc supervisorMvc;
    private MockMvc operatorMvc;
    private Instant windowFrom;
    private Instant windowTo;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute((java.sql.Connection con) -> {
            boolean priorAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                try (var ps = con.prepareStatement(
                        "SELECT set_config('stationshift.reading_correction', 'on', true)")) {
                    ps.execute();
                }
                try (var st = con.createStatement()) {
                    st.executeUpdate("DELETE FROM logbook_reading");
                }
                con.commit();
            } catch (Exception ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(priorAutoCommit);
            }
            return null;
        });
        jdbcTemplate.update("DELETE FROM logbook_parameter");
        jdbcTemplate.update("DELETE FROM logbook_equipment");
        jdbcTemplate.update("DELETE FROM logbook_area");

        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                VIEWER_ID,
                "Viewer",
                ActorRole.VIEWER,
                "viewer-m55");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                SUPERVISOR_ID,
                "Supervisor",
                ActorRole.SUPERVISOR,
                SUPERVISOR_PASSWORD);
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "operator-m55@factory.com",
                "Operator",
                ActorRole.OPERATOR,
                "operator-m55");

        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(springMvc));
        viewerMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, VIEWER_ID, "viewer-m55"));
        supervisorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, SUPERVISOR_ID, SUPERVISOR_PASSWORD));
        operatorMvc = AuthTestSupport.secureMvc(
                webApplicationContext,
                AuthTestSupport.login(springMvc, "operator-m55@factory.com", "operator-m55"));

        seedCatalog();
        windowTo = Instant.now();
        windowFrom = windowTo.minus(Duration.ofHours(12));
    }

    @Test
    void sfM5501MonitorOverviewDistinctOnLatestStateAndStatusClassification() throws Exception {
        UUID equipId = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID p1 = parameterId(equipId, "P1");
        UUID p2 = parameterId(equipId, "P2");
        UUID p3 = parameterId(equipId, "P3");

        insertReading("INDORE", "LINE-01", equipId, p1, "60", 60d, "operator-1", windowTo.minus(Duration.ofHours(4)));
        insertReading("INDORE", "LINE-01", equipId, p1, "25", 25d, "operator-1", windowTo.minus(Duration.ofHours(1)));
        insertReading("INDORE", "LINE-01", equipId, p2, "20", 20d, "operator-2", windowTo.minus(Duration.ofHours(3)));
        insertReading("INDORE", "LINE-01", equipId, p2, "85", 85d, "operator-2", windowTo.minus(Duration.ofMinutes(30)));

        String from = windowFrom.toString();
        String to = windowTo.toString();

        supervisorMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from)
                        .param("to", to))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.readingsCount").value(4))
                .andExpect(jsonPath("$.summary.operatorsCount").value(2))
                .andExpect(jsonPath("$.summary.outOfRangeCount").value(1))
                .andExpect(jsonPath("$.summary.noReadingCount").value(1))
                .andExpect(jsonPath("$.summary.totalParameters").value(3));

        viewerMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from)
                        .param("to", to))
                .andExpect(status().isOk());

        MvcResult body = supervisorMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from)
                        .param("to", to))
                .andReturn();
        JsonNode root = objectMapper.readTree(body.getResponse().getContentAsString());
        JsonNode equipment = root.get("equipment").get(0);
        assertParamStatus(equipment, "P1", "ok", "25");
        assertParamStatus(equipment, "P2", "out_of_range", "85");
        assertParamStatus(equipment, "P3", "no_reading", null);
    }

    @Test
    void sfM5502ExportRbacEnforcement() throws Exception {
        UUID equipId = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID p1 = parameterId(equipId, "P1");
        insertReading("INDORE", "LINE-01", equipId, p1, "10", 10d, "operator-1", windowTo.minus(Duration.ofHours(1)));

        for (MockMvc mvc : List.of(viewerMvc, operatorMvc, supervisorMvc)) {
            mvc.perform(get("/api/logbook/admin/readings/export/count").param("siteId", "INDORE"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mvc.perform(get("/api/logbook/admin/readings/export").param("siteId", "INDORE"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        springMvc.perform(get("/api/logbook/admin/readings/export/count").param("siteId", "INDORE"))
                .andExpect(status().isUnauthorized());

        MvcResult count = adminMvc.perform(get("/api/logbook/admin/readings/export/count")
                        .param("siteId", "INDORE")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andReturn();

        long expected = objectMapper.readTree(count.getResponse().getContentAsString()).get("count").asLong();
        assertThat(expected).isEqualTo(1L);
        MvcResult csv = adminMvc.perform(get("/api/logbook/admin/readings/export")
                        .param("siteId", "INDORE")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        byte[] raw = csv.getResponse().getContentAsByteArray();
        long dataRows = new String(raw, StandardCharsets.UTF_8).lines().skip(1).count();
        assertThat(dataRows).isEqualTo(expected);
    }

    @Test
    void sfM5503MultiSiteLineIsolationAndWindowValidation() throws Exception {
        UUID indoreEq = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID puneEq = equipmentId("PUNE", "LINE-01", "EQ-PUN-1");
        UUID p1 = parameterId(indoreEq, "P1");
        UUID puneP = parameterId(puneEq, "Steam pressure");
        insertReading("INDORE", "LINE-01", indoreEq, p1, "1", 1d, "op", windowTo.minus(Duration.ofHours(1)));
        insertReading("PUNE", "LINE-01", puneEq, puneP, "2", 2d, "op", windowTo.minus(Duration.ofHours(1)));

        UUID line02Eq = equipmentId("INDORE", "LINE-02", "MON-L2");
        UUID l2p = parameterId(line02Eq, "L2-P1");
        insertReading("INDORE", "LINE-02", line02Eq, l2p, "3", 3d, "op", windowTo.minus(Duration.ofHours(1)));

        adminMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.readingsCount").value(2));

        adminMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.readingsCount").value(1));

        adminMvc.perform(get("/api/logbook/monitor/overview").param("siteId", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        Instant badFrom = windowTo.minus(Duration.ofDays(94));
        adminMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("from", badFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

        adminMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "NO-SUCH-LINE")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINE_NOT_FOUND"));
    }

    @Test
    @Tag("SF-M52")
    void sfM52ReadingSeriesStatsWithInterval() throws Exception {
        UUID equipId = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID p1 = parameterId(equipId, "P1");
        UUID qrToken = jdbcTemplate.queryForObject(
                "SELECT qr_token FROM logbook_equipment WHERE id = ?", UUID.class, equipId);
        Instant t0 = Instant.parse("2026-06-01T10:00:00Z");
        insertReading("INDORE", "LINE-01", equipId, p1, "10", 10.0, "op", t0);
        insertReading("INDORE", "LINE-01", equipId, p1, "20", 20.0, "op", t0.plusSeconds(30));
        insertReading("INDORE", "LINE-01", equipId, p1, "30", 30.0, "op", t0.plusSeconds(90));

        supervisorMvc.perform(get("/api/logbook/readings/series")
                        .param("qrToken", qrToken.toString())
                        .param("parameterId", p1.toString())
                        .param("from", t0.toString())
                        .param("to", t0.plusSeconds(120).toString())
                        .param("interval", "1m"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interval").value("1m"))
                .andExpect(jsonPath("$.summary.sampleCount").value(3))
                .andExpect(jsonPath("$.summary.max").value(30.0))
                .andExpect(jsonPath("$.summary.avg").value(20.0))
                .andExpect(jsonPath("$.buckets.length()").value(2));
    }

    @Test
    void sfM5504StreamingKeysetPaginationBomAndFormulaNeutralization() throws Exception {
        UUID equipId = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID p1 = parameterId(equipId, "P1");
        Instant shared = windowTo.minus(Duration.ofHours(2));
        UUID id1 = UuidCreator.getTimeOrderedEpoch();
        UUID id2 = UuidCreator.getTimeOrderedEpoch();
        UUID id3 = UuidCreator.getTimeOrderedEpoch();
        insertReadingWithId(
                id1, "INDORE", "LINE-01", equipId, p1, "=SUM(A1)", null, "op", shared.minusSeconds(10));
        insertReadingWithId(id2, "INDORE", "LINE-01", equipId, p1, "+cmd", null, "op", shared.minusSeconds(5));
        insertReadingWithId(
                id3, "INDORE", "LINE-01", equipId, p1, "-cmd", null, "op", shared);
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                p1,
                "-12.5",
                -12.5,
                "op",
                shared.plusSeconds(5));
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                p1,
                "@x",
                null,
                "op",
                shared.plusSeconds(10));
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                p1,
                "\tpayload",
                null,
                "op",
                shared.plusSeconds(15));
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                p1,
                "\rpayload",
                null,
                "op",
                shared.plusSeconds(20));

        Long dbCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM logbook_reading WHERE site_id = ? AND line_id = ?",
                Long.class,
                "INDORE",
                "LINE-01");
        assertThat(dbCount).isEqualTo(7L);

        adminMvc.perform(get("/api/logbook/admin/readings/export/count")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(7));

        MvcResult csv = adminMvc.perform(get("/api/logbook/admin/readings/export")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andReturn();

        byte[] raw = csv.getResponse().getContentAsByteArray();
        assertThat(raw[0]).isEqualTo((byte) 0xEF);
        assertThat(raw[1]).isEqualTo((byte) 0xBB);
        assertThat(raw[2]).isEqualTo((byte) 0xBF);
        String text = new String(raw, StandardCharsets.UTF_8);
        assertThat(text).contains(",-12.5,");
        assertThat(text).contains("'=SUM(A1)");
        assertThat(text).contains("parameter_source");
    }

    @Test
    @Tag("SF-M59-03")
    void sfM5903MonitorExportAndTimelineSurfaceAdhocReadings() throws Exception {
        UUID equipId = equipmentId("INDORE", "LINE-01", "MON-EQ");
        UUID p1 = parameterId(equipId, "P1");
        Instant at = windowTo.minus(Duration.ofHours(1));
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                p1,
                "5",
                5d,
                "op",
                at.minusSeconds(30));
        insertAdhocReading(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipId,
                "=cmd",
                "+bar",
                "@x",
                "op",
                at);
        MvcResult overview = adminMvc.perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(overview.getResponse().getContentAsString());
        assertThat(body.get("summary").get("discrepancyCount").asInt()).isZero();
        boolean foundAdhoc = false;
        for (JsonNode eq : body.get("equipment")) {
            for (JsonNode param : eq.get("parameters")) {
                if ("=cmd".equals(param.get("parameterName").asText())) {
                    foundAdhoc = true;
                    assertThat(param.get("unregistered").asBoolean()).isTrue();
                    assertThat(param.get("status").asText()).isEqualTo("ok");
                    assertThat(param.get("liveTelemetry").isNull()).isTrue();
                }
            }
        }
        assertThat(foundAdhoc).isTrue();
        adminMvc.perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString())
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));
        Long exportCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM logbook_reading WHERE site_id = 'INDORE' AND line_id = 'LINE-01'",
                Long.class);
        adminMvc.perform(get("/api/logbook/admin/readings/export/count")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(exportCount.intValue()));
        MvcResult csv = adminMvc.perform(get("/api/logbook/admin/readings/export")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", windowFrom.toString())
                        .param("to", windowTo.toString()))
                .andExpect(status().isOk())
                .andReturn();
        String csvText = new String(csv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csvText).contains("unregistered");
        assertThat(csvText).contains("'=cmd");
        assertThat(csvText).contains("'+bar");
        assertThat(csvText).contains("'@x");
        assertThat(readingRetentionGuard.readingCount("INDORE", "LINE-01")).isGreaterThan(0);
        var windowRows = readingWindowPort.findInWindow("INDORE", "LINE-01", windowFrom, windowTo, 50);
        assertThat(windowRows).hasSize(1);
        assertThat(windowRows.get(0).parameterId()).isEqualTo(p1);
    }

    private void assertParamStatus(JsonNode equipment, String name, String status, String value)
            throws Exception {
        for (JsonNode param : equipment.get("parameters")) {
            if (name.equals(param.get("parameterName").asText())) {
                assertThat(param.get("status").asText()).isEqualTo(status);
                if (value == null) {
                    assertThat(param.get("latestValueText").isNull()).isTrue();
                } else {
                    assertThat(param.get("latestValueText").asText()).isEqualTo(value);
                }
                return;
            }
        }
        throw new AssertionError("parameter not found: " + name);
    }

    private void seedCatalog() throws Exception {
        MockMultipartFile monitor = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"MON-EQ", "AreaA", "P1", "u", "10", "50"},
                new String[] {"MON-EQ", "AreaA", "P2", "u", "10", "50"},
                new String[] {"MON-EQ", "AreaA", "P3", "u", "0", "100"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(monitor)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());

        MockMultipartFile line02 = CatalogXlsxTestSupport.multipart(
                Collections.singletonList(new String[] {"MON-L2", "AreaB", "L2-P1", "u", "0", "10"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(line02)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-02"))
                .andExpect(status().isOk());

        MockMultipartFile pune = CatalogXlsxTestSupport.multipart(
                Collections.singletonList(new String[] {"EQ-PUN-1", "Boiler", "Steam pressure", "bar", "0", "20"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(pune)
                        .param("siteId", "PUNE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private UUID equipmentId(String siteId, String lineId, String businessId) throws Exception {
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment")
                        .param("siteId", siteId)
                        .param("lineId", lineId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        for (JsonNode row : body) {
            if (businessId.equals(row.get("businessId").asText())) {
                return UUID.fromString(row.get("id").asText());
            }
        }
        throw new IllegalStateException("equipment not found: " + businessId);
    }

    private UUID parameterId(UUID equipmentId, String name) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM logbook_parameter WHERE equipment_id = ? AND name = ?",
                UUID.class,
                equipmentId,
                name);
    }

    private void insertReading(
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt) {
        insertReadingWithId(
                UuidCreator.getTimeOrderedEpoch(),
                siteId,
                lineId,
                equipmentId,
                parameterId,
                valueText,
                valueNumeric,
                recordedBy,
                recordedAt);
    }

    private void insertReadingWithId(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, value_text, value_numeric,
                    recorded_by, recorded_at, idempotency_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                siteId,
                lineId,
                equipmentId,
                parameterId,
                valueText,
                valueNumeric,
                recordedBy,
                Timestamp.from(recordedAt),
                id.toString());
    }

    private void insertAdhocReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            String adhocName,
            String adhocUnit,
            String valueText,
            String recordedBy,
            Instant recordedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
                    value_text, recorded_by, recorded_at, idempotency_key)
                VALUES (?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?)
                """,
                id,
                siteId,
                lineId,
                equipmentId,
                adhocName,
                adhocUnit,
                valueText,
                recordedBy,
                Timestamp.from(recordedAt),
                "adhoc-" + id);
    }
}
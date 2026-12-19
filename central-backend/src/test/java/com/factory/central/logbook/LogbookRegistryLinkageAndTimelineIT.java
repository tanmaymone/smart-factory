package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.AlarmDirection;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.logbook.service.DiscrepancyEvaluator;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M57")
class LogbookRegistryLinkageAndTimelineIT {

    private static final String TAG_CODE = "M57_PRESSURE_A";
    private static final Instant TIMELINE_ANCHOR = Instant.parse("2030-06-15T12:00:00Z");
    private static final UUID CMD_MSB_HIGH = UUID.fromString("80000000-0000-4000-8000-000000000010");
    private static final UUID CMD_MSB_LOW = UUID.fromString("7fffffff-ffff-4fff-bfff-fffffffffff0");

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
        registry.add("app.logbook.public-base-url", () -> "https://sf.local");
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TagMappingRepository tagMappingRepository;
    @Autowired private LineRepository lineRepository;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LatestTagCache latestTagCache;
    @Autowired private EdgeHealthCache edgeHealthCache;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private UUID activeTagId;
    private Instant monitorFrom;
    private Instant monitorTo;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM tag_mappings WHERE tag_code LIKE 'M57_%'");
        jdbcTemplate.update("DELETE FROM logbook_correction_request");
        clearReadingsInStationShift();
        jdbcTemplate.update("DELETE FROM logbook_parameter");
        jdbcTemplate.update("DELETE FROM logbook_equipment");
        jdbcTemplate.update("DELETE FROM logbook_area");
        Cookie adminCookie = AuthTestSupport.adminSession(springMvc);
        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, adminCookie);
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "viewer-m57@factory.com",
                "Viewer",
                ActorRole.VIEWER,
                "viewer-m57");
        Cookie viewerCookie = AuthTestSupport.login(springMvc, "viewer-m57@factory.com", "viewer-m57");
        viewerMvc = AuthTestSupport.secureMvc(webApplicationContext, viewerCookie);
        lineRepository
                .findById(new LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.ACTIVE);
                    lineRepository.save(line);
                });
        lineRepository
                .findById(new LineId("INDORE", "LINE-02"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.ACTIVE);
                    lineRepository.save(line);
                });
        activeTagId = seedActiveTag("INDORE", "LINE-01", TAG_CODE);
        seedDraftTag("INDORE", "LINE-01", "M57_PRESSURE_DRAFT");
        importMinimalEquipment();
        Instant now = Instant.now();
        monitorFrom = now.minus(2, ChronoUnit.HOURS);
        monitorTo = now.plus(5, ChronoUnit.MINUTES);
    }

    @Test
    void sfM5701DiscrepancyCalculationAndSuppressionMatrix() throws Exception {
        UUID equipmentId = equipmentId("INDORE", "LINE-01", "EQ-57");
        UUID parameterId = parameterId(equipmentId, "Pressure");
        UUID qrToken = qrTokenForEquipment(equipmentId);
        linkParameter(parameterId, activeTagId, 2.0);
        insertReading(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                "15",
                15.0,
                Instant.now());

        Instant sampleAt = Instant.now();
        putEdgeOnline(sampleAt);

        putLiveTag(10.0, "GOOD", sampleAt);
        assertLiveTelemetry(
                qrToken,
                true,
                null,
                false,
                "GOOD",
                null,
                10.0);

        putLiveTag(13.0, "GOOD", sampleAt);
        assertLiveTelemetry(qrToken, false, null, false, "GOOD", null, 13.0);

        putEdgeOffline(sampleAt);
        putLiveTag(10.0, "GOOD", sampleAt);
        assertLiveTelemetry(
                qrToken,
                false,
                DiscrepancyEvaluator.TELEMETRY_STALE,
                true,
                "GOOD",
                "EDGE_OFFLINE",
                10.0);

        putEdgeIdle(sampleAt);
        putLiveTag(10.0, "GOOD", sampleAt);
        assertLiveTelemetry(qrToken, true, null, false, "GOOD", null, 10.0);

        putEdgeOnline(sampleAt);
        putLiveTag(10.0, "BAD", sampleAt);
        assertLiveTelemetry(
                qrToken, false, DiscrepancyEvaluator.QUALITY_NOT_GOOD, false, "BAD", null, 10.0);
        putLiveTag(10.0, "UNCERTAIN", sampleAt);
        assertLiveTelemetry(
                qrToken,
                false,
                DiscrepancyEvaluator.QUALITY_NOT_GOOD,
                false,
                "UNCERTAIN",
                null,
                10.0);

        putLiveTag("RUNNING", "GOOD", sampleAt);
        assertLiveTelemetry(
                qrToken,
                false,
                DiscrepancyEvaluator.LIVE_NON_NUMERIC,
                false,
                "GOOD",
                null,
                null);

        insertReading(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                "OK",
                null,
                Instant.now().plusSeconds(1));
        putLiveTag(10.0, "GOOD", sampleAt);
        assertLiveTelemetry(
                qrToken,
                false,
                DiscrepancyEvaluator.MANUAL_VALUE_MISSING,
                false,
                "GOOD",
                null,
                10.0);

        insertReading(
                UuidCreator.getTimeOrderedEpoch(),
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                "15",
                15.0,
                Instant.now().plusSeconds(2));
        clearDiscrepancyDelta(parameterId);
        putLiveTag(10.0, "GOOD", sampleAt);
        assertLiveTelemetry(
                qrToken,
                false,
                DiscrepancyEvaluator.NO_THRESHOLD,
                false,
                "GOOD",
                null,
                10.0);
    }

    @Test
    void sfM5702ShiftTimelineMergeWindowCapAndPagination() throws Exception {
        UUID equipmentId = equipmentId("INDORE", "LINE-01", "EQ-57");
        UUID parameterId = parameterId(equipmentId, "Pressure");
        UUID readingAtT0 = UUID.fromString("a0000000-0000-4000-8000-000000000001");
        UUID readingOlder = UUID.fromString("a0000000-0000-4000-8000-000000000002");
        UUID correctionId = UUID.fromString("b0000000-0000-4000-8000-000000000003");
        UUID approvedRequestId = UUID.fromString("c0000000-0000-4000-8000-000000000004");
        UUID pendingRequestId = UUID.fromString("c0000000-0000-4000-8000-000000000005");
        UUID rejectedRequestId = UUID.fromString("c0000000-0000-4000-8000-000000000006");

        Instant to = TIMELINE_ANCHOR;
        Instant from = to.minus(1, ChronoUnit.HOURS);

        insertCommandAudit(CMD_MSB_HIGH, "INDORE", "LINE-01", to);
        insertCommandAudit(CMD_MSB_LOW, "INDORE", "LINE-01", to);
        insertReading(readingAtT0, "INDORE", "LINE-01", equipmentId, parameterId, "10", 10.0, to);
        insertReading(
                readingOlder,
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                "9",
                9.0,
                to.minus(60, ChronoUnit.SECONDS));

        insertCorrectionRequest(
                approvedRequestId,
                readingOlder,
                "INDORE",
                "LINE-01",
                "APPROVED",
                to.minus(30, ChronoUnit.SECONDS),
                "admin@factory.com");
        insertReadingCorrection(
                correctionId,
                approvedRequestId,
                readingOlder,
                equipmentId,
                parameterId,
                "9",
                9.0,
                "11",
                11.0,
                to.minus(120, ChronoUnit.SECONDS));

        insertCorrectionRequest(
                pendingRequestId,
                readingAtT0,
                "INDORE",
                "LINE-01",
                "PENDING",
                to.minus(45, ChronoUnit.SECONDS),
                null);
        insertCorrectionRequest(
                rejectedRequestId,
                readingAtT0,
                "INDORE",
                "LINE-01",
                "REJECTED",
                to.minus(40, ChronoUnit.SECONDS),
                "admin@factory.com");

        MvcResult page0 = viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("page", "0")
                        .param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();

        MvcResult page1 = viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("page", "1")
                        .param("size", "3"))
                .andExpect(status().isOk())
                .andReturn();

        List<String> orderedIds = new ArrayList<>();
        orderedIds.addAll(eventIds(page0));
        orderedIds.addAll(eventIds(page1));
        assertThat(orderedIds)
                .containsExactly(
                        CMD_MSB_HIGH.toString(),
                        CMD_MSB_LOW.toString(),
                        readingAtT0.toString(),
                        readingOlder.toString(),
                        correctionId.toString());
        assertThat(new HashSet<>(orderedIds)).hasSize(5);
        assertThat(eventTypes(page0, page1)).noneMatch(t -> t.contains("PENDING") || t.contains("REJECTED"));
    }

    @Test
    void sfM5702RejectsOversizedWindow() throws Exception {
        Instant to = Instant.now();
        Instant from = to.minus(32, ChronoUnit.DAYS);
        viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from.toString())
                        .param("to", to.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void sfM5702ShiftTimelineEmptyWindow() throws Exception {
        Instant to = Instant.now();
        Instant from = to.minus(12, ChronoUnit.HOURS);
        viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("page", "0")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    @Test
    void sfM5703ActiveTagsFiltersDraftAndScope() throws Exception {
        adminMvc
                .perform(get("/api/logbook/admin/active-tags")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.tagCode == 'M57_PRESSURE_A')]").exists())
                .andExpect(jsonPath("$[?(@.tagCode == 'M57_PRESSURE_DRAFT')]").doesNotExist());
        viewerMvc
                .perform(get("/api/logbook/admin/active-tags")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isForbidden());
    }

    @Test
    void sfM5703WizardRejectsDraftTag() throws Exception {
        UUID draftId = seedDraftTag("INDORE", "LINE-01", "M57_TEMP_DRAFT_WIZ");
        String body =
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "equipmentBusinessId": "EQ-WIZ",
                  "items": [{"tagId": "%s"}]
                }
                """
                        .formatted(draftId);
        adminMvc
                .perform(post("/api/logbook/admin/parameters/from-active-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LINKED_TAG_NOT_ACTIVE"));
    }

    @Test
    void sfM5703ActiveTagWizardIdempotencyAndCascadeSetNull() throws Exception {
        String body =
                """
                {"siteId":"INDORE","lineId":"LINE-01","equipmentBusinessId":"EQ-M57-WIZ","items":[{"tagId":"%s","discrepancyDelta":1.5}]}
                """
                        .formatted(activeTagId);
        MvcResult first = adminMvc
                .perform(post("/api/logbook/admin/parameters/from-active-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipmentCreated").value(true))
                .andExpect(jsonPath("$.parametersCreated").value(1))
                .andReturn();
        JsonNode created = objectMapper.readTree(first.getResponse().getContentAsString());
        String qrToken = created.get("qrToken").asText();

        String bodyUpdate =
                """
                {"siteId":"INDORE","lineId":"LINE-01","equipmentBusinessId":"EQ-M57-WIZ","items":[{"tagId":"%s","discrepancyDelta":2.5}]}
                """
                        .formatted(activeTagId);
        adminMvc
                .perform(post("/api/logbook/admin/parameters/from-active-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipmentCreated").value(false))
                .andExpect(jsonPath("$.parametersCreated").value(0))
                .andExpect(jsonPath("$.parametersUpdated").value(1))
                .andExpect(jsonPath("$.qrToken").value(qrToken));

        adminMvc.perform(delete("/api/registry/tags/" + activeTagId)).andExpect(status().isNoContent());

        viewerMvc
                .perform(get("/api/logbook/equipment/by-qr/" + qrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parameters[0].liveTelemetry").isEmpty());
        MvcResult monitorAfter = viewerMvc
                .perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", monitorFrom.toString())
                        .param("to", monitorTo.toString()))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode equipment : objectMapper.readTree(monitorAfter.getResponse().getContentAsString()).get("equipment")) {
            if ("EQ-M57-WIZ".equals(equipment.get("businessId").asText())) {
                for (JsonNode param : equipment.get("parameters")) {
                    assertThat(param.get("liveTelemetry").isNull()).isTrue();
                }
            }
        }
        viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", monitorFrom.toString())
                        .param("to", monitorTo.toString()))
                .andExpect(status().isOk());
    }

    @Test
    void sfM5704ViewerCanReadTimelineAdminGated() throws Exception {
        Instant to = Instant.now();
        Instant from = to.minus(1, ChronoUnit.HOURS);
        viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("from", from.toString())
                        .param("to", to.toString()))
                .andExpect(status().isOk());
        springMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("from", from.toString())
                        .param("to", to.toString()))
                .andExpect(status().isUnauthorized());
        String body =
                """
                {"siteId":"INDORE","lineId":"LINE-01","equipmentBusinessId":"EQ-57","items":[{"tagId":"%s"}]}
                """
                        .formatted(activeTagId);
        viewerMvc
                .perform(post("/api/logbook/admin/parameters/from-active-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void sfM5704NullableLineIdAndMultiSiteIsolation() throws Exception {
        importLine02Equipment();
        importPuneEquipment();
        Instant mark = TIMELINE_ANCHOR.plus(2, ChronoUnit.HOURS);
        Instant to = mark.plus(30, ChronoUnit.MINUTES);
        Instant from = mark.minus(30, ChronoUnit.MINUTES);

        UUID eq01 = equipmentId("INDORE", "LINE-01", "EQ-57");
        UUID eq02 = equipmentId("INDORE", "LINE-02", "EQ-M57-L2");
        UUID eqPune = equipmentId("PUNE", "LINE-01", "EQ-M57-PUN");
        UUID p01 = parameterId(eq01, "Pressure");
        UUID p02 = parameterId(eq02, "L2-P");
        UUID pPune = parameterId(eqPune, "P-PUN");

        UUID cmd01 = UUID.fromString("d0000000-0000-4000-8000-000000000001");
        UUID cmd02 = UUID.fromString("d0000000-0000-4000-8000-000000000002");
        UUID cmdPune = UUID.fromString("d0000000-0000-4000-8000-000000000003");

        insertCommandAudit(cmd01, "INDORE", "LINE-01", mark);
        insertCommandAudit(cmd02, "INDORE", "LINE-02", mark);
        insertCommandAudit(cmdPune, "PUNE", "LINE-01", mark);
        insertReading(
                UUID.fromString("e0000000-0000-4000-8000-000000000001"),
                "INDORE",
                "LINE-01",
                eq01,
                p01,
                "1",
                1.0,
                mark);
        insertReading(
                UUID.fromString("e0000000-0000-4000-8000-000000000002"),
                "INDORE",
                "LINE-02",
                eq02,
                p02,
                "2",
                2.0,
                mark);
        insertReading(
                UUID.fromString("e0000000-0000-4000-8000-000000000003"),
                "PUNE",
                "LINE-01",
                eqPune,
                pPune,
                "3",
                3.0,
                mark);

        MvcResult line01 = viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items01 = objectMapper.readTree(line01.getResponse().getContentAsString()).get("items");
        assertThat(items01)
                .extracting(node -> node.get("eventId").asText())
                .containsExactly(cmd01.toString(), UUID.fromString("e0000000-0000-4000-8000-000000000001").toString());
        for (JsonNode item : items01) {
            assertThat(item.get("lineId").asText()).isEqualTo("LINE-01");
        }

        MvcResult siteIndore = viewerMvc
                .perform(get("/api/logbook/shift-timeline")
                        .param("siteId", "INDORE")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode itemsSite = objectMapper.readTree(siteIndore.getResponse().getContentAsString()).get("items");
        assertThat(itemsSite)
                .extracting(node -> node.get("eventId").asText())
                .containsExactlyInAnyOrder(
                        cmd01.toString(),
                        cmd02.toString(),
                        UUID.fromString("e0000000-0000-4000-8000-000000000001").toString(),
                        UUID.fromString("e0000000-0000-4000-8000-000000000002").toString());
        Set<String> lines = new HashSet<>();
        for (JsonNode item : itemsSite) {
            lines.add(item.get("lineId").asText());
            assertThat(item.get("siteId").asText()).isEqualTo("INDORE");
        }
        assertThat(lines).containsExactlyInAnyOrder("LINE-01", "LINE-02");
    }

    private void assertLiveTelemetry(
            UUID qrToken,
            boolean discrepancyFlag,
            String suppressedReason,
            boolean stale,
            String quality,
            String staleReason,
            Double liveNumeric)
            throws Exception {
        MvcResult byQr = viewerMvc
                .perform(get("/api/logbook/equipment/by-qr/" + qrToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode live =
                findLiveTelemetry(objectMapper.readTree(byQr.getResponse().getContentAsString()), "Pressure");
        assertThat(live).isNotNull();
        assertLiveSampleFields(live, stale, quality, staleReason, liveNumeric);
        String byQrSuppressed =
                suppressedReason != null ? suppressedReason : DiscrepancyEvaluator.MANUAL_VALUE_MISSING;
        assertThat(live.get("discrepancySuppressedReason").asText()).isEqualTo(byQrSuppressed);

        MvcResult monitor = viewerMvc
                .perform(get("/api/logbook/monitor/overview")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("from", monitorFrom.toString())
                        .param("to", monitorTo.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode monitorLive = findMonitorLiveTelemetry(
                objectMapper.readTree(monitor.getResponse().getContentAsString()), "Pressure");
        assertTelemetryFields(monitorLive, discrepancyFlag, suppressedReason, stale, quality, staleReason, liveNumeric);
    }

    private static void assertLiveSampleFields(
            JsonNode live, boolean stale, String quality, String staleReason, Double liveNumeric) {
        assertThat(live.get("stale").asBoolean()).isEqualTo(stale);
        assertThat(live.get("liveQuality").asText()).isEqualTo(quality);
        if (staleReason == null) {
            assertThat(live.get("staleReason").isNull()).isTrue();
        } else {
            assertThat(live.get("staleReason").asText()).isEqualTo(staleReason);
        }
        if (liveNumeric == null) {
            assertThat(live.get("liveNumericValue").isNull()).isTrue();
        } else {
            assertThat(live.get("liveNumericValue").asDouble()).isEqualTo(liveNumeric);
        }
    }

    private static void assertTelemetryFields(
            JsonNode live,
            boolean discrepancyFlag,
            String suppressedReason,
            boolean stale,
            String quality,
            String staleReason,
            Double liveNumeric) {
        assertLiveSampleFields(live, stale, quality, staleReason, liveNumeric);
        assertThat(live.get("discrepancyFlag").asBoolean()).isEqualTo(discrepancyFlag);
        if (suppressedReason == null) {
            assertThat(live.get("discrepancySuppressedReason").isNull()).isTrue();
        } else {
            assertThat(live.get("discrepancySuppressedReason").asText()).isEqualTo(suppressedReason);
        }
    }

    private static JsonNode findLiveTelemetry(JsonNode byQr, String parameterName) {
        for (JsonNode param : byQr.get("parameters")) {
            if (parameterName.equals(param.get("name").asText())) {
                return param.get("liveTelemetry");
            }
        }
        throw new AssertionError("parameter not found: " + parameterName);
    }

    private static JsonNode findMonitorLiveTelemetry(JsonNode overview, String parameterName) {
        for (JsonNode equipment : overview.get("equipment")) {
            for (JsonNode param : equipment.get("parameters")) {
                if (parameterName.equals(param.get("parameterName").asText())) {
                    return param.get("liveTelemetry");
                }
            }
        }
        throw new AssertionError("monitor parameter not found: " + parameterName);
    }

    private void putLiveTag(Object value, String quality, Instant timestamp) {
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                TAG_CODE,
                value,
                quality,
                timestamp,
                AlarmSeverity.NONE,
                AlarmDirection.LOW));
    }

    private void putEdgeOnline(Instant receivedAt) {
        edgeHealthCache.put(new EdgeHealthState(
                "INDORE", receivedAt, receivedAt, true, "UP", null, "OPC_UA", "opc.tcp://127.0.0.1", 0));
    }

    private void putEdgeOffline(Instant receivedAt) {
        Instant staleHeartbeat = receivedAt.minus(Duration.ofMinutes(30));
        edgeHealthCache.put(new EdgeHealthState(
                "INDORE", staleHeartbeat, staleHeartbeat, false, "UP", null, "OPC_UA", "opc.tcp://127.0.0.1", 0));
    }

    private void putEdgeIdle(Instant receivedAt) {
        edgeHealthCache.put(new EdgeHealthState(
                "INDORE", receivedAt, receivedAt, false, "IDLE", null, "OPC_UA", "opc.tcp://127.0.0.1", 0));
    }

    private void linkParameter(UUID parameterId, UUID tagId, double delta) throws Exception {
        adminMvc
                .perform(put("/api/logbook/admin/parameters/" + parameterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"linkedTagId\":\"%s\",\"discrepancyDelta\":%s}".formatted(tagId, delta)))
                .andExpect(status().isOk());
    }

    private void clearDiscrepancyDelta(UUID parameterId) throws Exception {
        adminMvc
                .perform(put("/api/logbook/admin/parameters/" + parameterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clearDiscrepancyDelta\":true}"))
                .andExpect(status().isOk());
    }

    private List<String> eventIds(MvcResult result) throws Exception {
        List<String> ids = new ArrayList<>();
        for (JsonNode item : objectMapper.readTree(result.getResponse().getContentAsString()).get("items")) {
            ids.add(item.get("eventId").asText());
        }
        return ids;
    }

    private List<String> eventTypes(MvcResult... results) throws Exception {
        List<String> types = new ArrayList<>();
        for (MvcResult result : results) {
            for (JsonNode item : objectMapper.readTree(result.getResponse().getContentAsString()).get("items")) {
                types.add(item.get("eventType").asText() + ":" + item.get("summary").asText());
            }
        }
        return types;
    }

    private UUID seedActiveTag(String siteId, String lineId, String code) {
        TagMapping tag = new TagMapping(
                UuidCreator.getTimeOrderedEpoch(),
                siteId,
                lineId,
                code,
                code,
                Protocol.OPC_UA,
                "opc.tcp://127.0.0.1:4840",
                "ns=2;s=" + code,
                TagDataType.FLOAT,
                "bar",
                false,
                0.0,
                100.0,
                0.1,
                null,
                null,
                null,
                null,
                null,
                RegistryLifecycle.ACTIVE);
        return tagMappingRepository.save(tag).getId();
    }

    private UUID seedDraftTag(String siteId, String lineId, String code) {
        TagMapping tag = new TagMapping(
                UuidCreator.getTimeOrderedEpoch(),
                siteId,
                lineId,
                code,
                code,
                Protocol.OPC_UA,
                "opc.tcp://127.0.0.1:4840",
                "ns=2;s=" + code,
                TagDataType.FLOAT,
                "bar",
                false,
                0.0,
                100.0,
                0.1,
                null,
                null,
                null,
                null,
                null,
                RegistryLifecycle.DRAFT);
        return tagMappingRepository.save(tag).getId();
    }

    private void clearReadingsInStationShift() {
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
    }

    private void importMinimalEquipment() throws Exception {
        byte[] xlsx = CatalogXlsxTestSupport.bytes(List.<String[]>of(
                new String[] {"EQ-57", "Area-A", "Pressure", "bar", "0", "25"}));
        adminMvc
                .perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                        "/api/logbook/admin/catalog/import")
                                .file(new org.springframework.mock.web.MockMultipartFile(
                                        "file",
                                        "catalog.xlsx",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        xlsx))
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        assertThat(activeTagId).isNotNull();
    }

    private void importLine02Equipment() throws Exception {
        byte[] xlsx = CatalogXlsxTestSupport.bytes(List.<String[]>of(
                new String[] {"EQ-M57-L2", "Area-B", "L2-P", "bar", "0", "25"}));
        adminMvc
                .perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                        "/api/logbook/admin/catalog/import")
                                .file(new org.springframework.mock.web.MockMultipartFile(
                                        "file",
                                        "catalog.xlsx",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        xlsx))
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-02"))
                .andExpect(status().isOk());
    }

    private void importPuneEquipment() throws Exception {
        byte[] xlsx = CatalogXlsxTestSupport.bytes(List.<String[]>of(
                new String[] {"EQ-M57-PUN", "Area-P", "P-PUN", "bar", "0", "25"}));
        adminMvc
                .perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                        "/api/logbook/admin/catalog/import")
                                .file(new org.springframework.mock.web.MockMultipartFile(
                                        "file",
                                        "catalog.xlsx",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        xlsx))
                                .param("siteId", "PUNE")
                                .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private UUID equipmentId(String siteId, String lineId, String businessId) throws Exception {
        MvcResult list = adminMvc
                .perform(get("/api/logbook/admin/equipment")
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

    private UUID qrTokenForEquipment(UUID equipmentId) {
        return jdbcTemplate.queryForObject(
                "SELECT qr_token FROM logbook_equipment WHERE id = ?", UUID.class, equipmentId);
    }

    private UUID parameterId(UUID equipmentId, String name) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM logbook_parameter WHERE equipment_id = ? AND name = ?", UUID.class, equipmentId, name);
    }

    private void insertReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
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
                "operator-m57@factory.com",
                Timestamp.from(recordedAt),
                id.toString());
    }

    private void insertCommandAudit(UUID commandId, String siteId, String lineId, Instant createdAt) {
        jdbcTemplate.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by, reason, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                commandId,
                siteId,
                lineId,
                "M57_CMD",
                "42",
                "operator-m57@factory.com",
                "M57 timeline",
                "ACKED",
                Timestamp.from(createdAt));
    }

    private void insertCorrectionRequest(
            UUID id,
            UUID readingId,
            String siteId,
            String lineId,
            String status,
            Instant requestedAt,
            String reviewedBy) {
        boolean reviewed = "APPROVED".equals(status) || "REJECTED".equals(status);
        jdbcTemplate.update(
                """
                INSERT INTO logbook_correction_request (
                    id, reading_id, site_id, line_id, action, proposed_value_text, reason,
                    requested_by, requested_at, status, reviewed_by, reviewed_at)
                VALUES (?, ?, ?, ?, 'UPDATE', '11', 'M57 correction', 'operator-m57@factory.com', ?, ?, ?, ?)
                """,
                id,
                readingId,
                siteId,
                lineId,
                Timestamp.from(requestedAt),
                status,
                reviewed ? reviewedBy : null,
                reviewed ? Timestamp.from(requestedAt.plusSeconds(1)) : null);
    }

    private void insertReadingCorrection(
            UUID id,
            UUID requestId,
            UUID readingId,
            UUID equipmentId,
            UUID parameterId,
            String priorText,
            Double priorNumeric,
            String newText,
            Double newNumeric,
            Instant correctedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading_correction (
                    id, reading_id, action, request_id, equipment_id, parameter_id,
                    recorded_by, recorded_at, prior_value_text, prior_value_numeric,
                    new_value_text, new_value_numeric, corrected_by, corrected_at)
                VALUES (?, ?, 'UPDATE', ?, ?, ?, 'operator-m57@factory.com', ?, ?, ?, ?, ?, 'admin@factory.com', ?)
                """,
                id,
                readingId,
                requestId,
                equipmentId,
                parameterId,
                Timestamp.from(correctedAt.minus(1, ChronoUnit.HOURS)),
                priorText,
                priorNumeric,
                newText,
                newNumeric,
                Timestamp.from(correctedAt));
    }
}
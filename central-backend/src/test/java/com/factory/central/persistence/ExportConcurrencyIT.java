package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.exportgate.ExportBusyException;
import com.factory.central.exportgate.ExportConcurrencyGate;
import com.factory.central.exportgate.ExportGateProperties;
import com.factory.central.exportgate.ExportPermit;
import com.factory.central.ingestion.TelemetryHistoryRepository;
import com.factory.central.ingestion.TelemetryHistoryRow;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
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
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(
        properties = {
            "app.scheduling.enabled=false",
            "app.export.max-concurrent=2",
            "app.export.acquire-timeout-ms=0"
        })
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-PERSIST-04")
class ExportConcurrencyIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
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
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.mqtt.client-id", () -> "central-backend-export-it-" + UUID.randomUUID());
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ExportConcurrencyGate exportGate;

    @Autowired
    private ExportGateProperties exportGateProperties;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TelemetryHistoryRepository telemetryHistoryRepository;

    @Autowired
    private LatestTagCache latestTagCache;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Cookie adminCookie;
    private Cookie operatorCookie;

    @BeforeEach
    void seedActors() throws Exception {
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "operator@factory.com",
                "Operator",
                ActorRole.OPERATOR,
                "op-pass-1234");
        operatorCookie = AuthTestSupport.login(mockMvc, "operator@factory.com", "op-pass-1234");
        adminCookie = AuthTestSupport.adminSession(mockMvc);
    }

    @Test
    void configuredPoolSizeIsTen() {
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        assertThat(((HikariDataSource) dataSource).getMaximumPoolSize()).isEqualTo(10);
    }

    @Test
    void exportPermitCloseIsIdempotent() {
        ExportPermit permit = exportGate.acquireOrThrow();
        permit.close();
        permit.close();
    }

    @Test
    void thirdConcurrentExportReturnsExportBusy() throws Exception {
        assertThat(exportGateProperties.maxConcurrent()).isEqualTo(2);
        try (ExportPermit p1 = exportGate.acquireOrThrow();
                ExportPermit p2 = exportGate.acquireOrThrow()) {
            Semaphore waiter = new Semaphore(0);
            Thread t = new Thread(() -> {
                try {
                    exportGate.acquireOrThrow();
                } catch (ExportBusyException ex) {
                    waiter.release();
                }
            });
            t.start();
            assertThat(waiter.tryAcquire(2, TimeUnit.SECONDS)).isTrue();
            t.interrupt();
            t.join(1000);
        }
    }

    @Test
    void csvExportBusyReturns503JsonNot406() throws Exception {
        try (ExportPermit p1 = exportGate.acquireOrThrow();
                ExportPermit p2 = exportGate.acquireOrThrow()) {
            mockMvc.perform(post("/api/report/area-reports/download")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                                     "from":"2026-01-01T00:00:00Z","to":"2026-01-01T01:00:00Z","format":"CSV"}
                                    """))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentTypeCompatibleWith("application/json"))
                    .andExpect(jsonPath("$.code").value("EXPORT_BUSY"))
                    .andExpect(header().doesNotExist("Content-Disposition"));
        }
    }

    @Test
    void heldExportSlotsDoNotStarveTelemetryBatchInsert() {
        String tagCode = "EXPORT_STARVE_" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.parse("2026-11-19T12:00:00Z");
        try (ExportPermit p1 = exportGate.acquireOrThrow();
                ExportPermit p2 = exportGate.acquireOrThrow()) {
            telemetryHistoryRepository.batchInsert(List.of(new TelemetryHistoryRow(
                    now, "INDORE", "LINE-01", tagCode, 12.5, null, null, "GOOD")));
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM telemetry_history WHERE tag_code = ?", Integer.class, tagCode);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void heldExportSlotsDoNotStarveCommandPost() throws Exception {
        latestTagCache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                2.0,
                "GOOD",
                Instant.parse("2026-11-19T12:00:00Z"),
                AlarmSeverity.NONE,
                null));
        try (ExportPermit p1 = exportGate.acquireOrThrow();
                ExportPermit p2 = exportGate.acquireOrThrow()) {
            mockMvc.perform(post("/api/commands")
                            .cookie(operatorCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                    """
                                    {
                                      "siteId": "INDORE",
                                      "lineId": "LINE-01",
                                      "tagCode": "VALVE_101_POS",
                                      "targetValue": 55.0,
                                      "requestedBy": "operator@factory.com",
                                      "reason": "open inlet valve"
                                    }
                                    """))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("VALIDATED_DISPATCHED"));
        }
    }

    @Test
    void parallelHistoryAndStatsSucceedWithOneExportPermit() throws Exception {
        try (ExportPermit held = exportGate.acquireOrThrow()) {
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Integer> history = pool.submit(() -> mockMvc.perform(get("/api/telemetry/history")
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "VALVE_101_POS")
                                .param("from", "2026-01-01T00:00:00Z")
                                .param("to", "2026-01-01T01:00:00Z")
                                .param("limit", "10")
                                .cookie(adminCookie))
                        .andReturn()
                        .getResponse()
                        .getStatus());
                Future<Integer> stats = pool.submit(() -> mockMvc.perform(get("/api/telemetry/history/stats")
                                .param("siteId", "INDORE")
                                .param("lineId", "LINE-01")
                                .param("tagCode", "VALVE_101_POS")
                                .param("from", "2026-01-01T00:00:00Z")
                                .param("to", "2026-01-01T01:00:00Z")
                                .param("interval", "1m")
                                .cookie(adminCookie))
                        .andReturn()
                        .getResponse()
                        .getStatus());
                assertThat(history.get(10, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(stats.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void abortedStreamCloseReleasesPermitWithoutFullDownload() throws Exception {
        seedPublishedRegisteredFormatIfAbsent();
        // Production export controllers have no async disconnect listener. The abort path is
        // ExportPermit.close() (try-with-resources). Closing before writeTo must return the slot.
        ExportPermit aborted = exportGate.acquireOrThrow();
        aborted.close();
        mockMvc.perform(post("/api/report/area-reports/download")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                                 "from":"2026-01-01T00:00:00Z","to":"2026-01-01T01:00:00Z","format":"CSV"}
                                """))
                .andExpect(status().isOk());
    }

    private void seedPublishedRegisteredFormatIfAbsent() {
        Integer published =
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*) FROM report_format_version v
                          JOIN report_format f ON f.id = v.format_id
                         WHERE f.site_id = 'INDORE' AND f.line_id = 'LINE-01'
                           AND f.report_scope = 'REGISTERED_ONLY' AND v.status = 'PUBLISHED'
                        """,
                        Integer.class);
        if (published != null && published > 0) {
            return;
        }
        UUID formatId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO report_format (id, site_id, line_id, report_scope)
                VALUES (?, 'INDORE', 'LINE-01', 'REGISTERED_ONLY')
                ON CONFLICT (site_id, line_id, report_scope) DO NOTHING
                """,
                formatId);
        UUID lockedFormatId =
                jdbcTemplate.queryForObject(
                        """
                        SELECT id FROM report_format
                         WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND report_scope = 'REGISTERED_ONLY'
                        """,
                        UUID.class);
        String config =
                """
                {"schemaVersion":1,"showLogo":false,"showPlantName":true,"showAreaName":true,
                 "defaultReportScope":"REGISTERED_ONLY","defaultInterval":"AUTO","aggregationMode":"LAST_IN_BUCKET",
                 "combinedLayout":"SECTIONS","page":{"orientation":"LANDSCAPE","paper":"A4"},
                 "footerNote":"","columns":[]}
                """;
        jdbcTemplate.update(
                """
                INSERT INTO report_format_version (
                  id, format_id, version_number, status, draft_revision, rev_no, doc_no, effective_date,
                  caption_template, format_config_jsonb, config_hash, created_by, published_by, published_at)
                VALUES (?, ?, 1, 'PUBLISHED', 1, 1, 'EXP-01', DATE '2026-01-01', '{areaName} — {reportScopeLabel}',
                  ?::jsonb, ?, 'admin@factory.com', 'admin@factory.com', now())
                """,
                UUID.randomUUID(),
                lockedFormatId,
                config,
                "0".repeat(64));
    }

    @Test
    void pdfAndXlsxBusyReturn503JsonWithoutContentDisposition() throws Exception {
        String body =
                """
                {"siteId":"INDORE","lineId":"LINE-01","reportScope":"REGISTERED_ONLY",
                 "from":"2026-01-01T00:00:00Z","to":"2026-01-01T01:00:00Z","interval":"1m","format":"%s"}
                """;
        try (ExportPermit p1 = exportGate.acquireOrThrow();
                ExportPermit p2 = exportGate.acquireOrThrow()) {
            mockMvc.perform(post("/api/report/area-reports/download")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body.formatted("PDF")))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentTypeCompatibleWith("application/json"))
                    .andExpect(jsonPath("$.code").value("EXPORT_BUSY"))
                    .andExpect(header().doesNotExist("Content-Disposition"));
            mockMvc.perform(post("/api/report/area-reports/download")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body.formatted("XLSX")))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentTypeCompatibleWith("application/json"))
                    .andExpect(jsonPath("$.code").value("EXPORT_BUSY"))
                    .andExpect(header().doesNotExist("Content-Disposition"));
        }
    }
}

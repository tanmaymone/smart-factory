package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.command.CommandErrorCode;
import com.factory.central.command.CommandExceptionHandler;
import com.factory.central.ingestion.IngestionErrorCode;
import com.factory.central.ingestion.IngestionExceptionHandler;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.web.LogbookExceptionHandler;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryErrorCode;
import com.factory.central.registry.RegistryExceptionHandler;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMappingRequest;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportExceptionHandler;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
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
@Tag("SF-PERSIST-08")
class SqlStateParityIT {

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
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private CommandExceptionHandler commandExceptionHandler;

    @Autowired
    private RegistryExceptionHandler registryExceptionHandler;

    @Autowired
    private LogbookExceptionHandler logbookExceptionHandler;

    @Autowired
    private IngestionExceptionHandler ingestionExceptionHandler;

    @Autowired
    private ReportExceptionHandler reportExceptionHandler;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(springMvc));
    }

    @Test
    void uniqueViolationMapsToTagCodeExists() throws Exception {
        TagMappingRequest request = tagRequest("INDORE", "LINE-01", "VALVE_101_POS");
        mockMvc.perform(post("/api/registry/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(RegistryErrorCode.TAG_CODE_EXISTS));
    }

    @Test
    void foreignKeyViolationMapsToLineNotFound() {
        DataAccessException ex = catchSql(() -> jdbc.update(
                """
                INSERT INTO tag_mappings (
                    id, site_id, line_id, tag_code, description, protocol, endpoint_url, external_address,
                    data_type, unit, writable, deadband, critical, lifecycle)
                VALUES (?, 'INDORE', 'NO_LINE', 'FK_PARITY', 'fk', 'OPC_UA', 'opc.tcp://localhost:53530',
                    'nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=9001', 'FLOAT', 'C', false, 0.2, false, 'DRAFT')
                """,
                UUID.randomUUID()));
        ResponseEntity<?> response = registryExceptionHandler.handleDataAccess(ex);
        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(objectMapper.valueToTree(response.getBody()).path("code").asText())
                .isEqualTo(RegistryErrorCode.LINE_NOT_FOUND);
    }

    @Test
    void checkViolationMapsToParameterBoundsInvalid() {
        UUID equipmentId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO logbook_equipment (
                    id, site_id, line_id, business_id, qr_token, active, created_at, updated_at)
                VALUES (?, 'INDORE', 'LINE-01', ?, ?, true, now(), now())
                """,
                equipmentId,
                "EQ-" + equipmentId,
                UUID.randomUUID());
        DataAccessException ex = catchSql(() -> jdbc.update(
                """
                INSERT INTO logbook_parameter (
                    id, equipment_id, name, min_value, max_value, active, created_at, updated_at)
                VALUES (?, ?, 'BOUNDS', 10, 1, true, now(), now())
                """,
                UUID.randomUUID(),
                equipmentId));
        ResponseEntity<?> response = logbookExceptionHandler.handleDataAccess(
                ex, new MockHttpServletRequest(), new MockHttpServletResponse());
        assertThat(response.getStatusCode().value()).isEqualTo(422);
        assertThat(objectMapper.valueToTree(response.getBody()).path("code").asText())
                .isEqualTo(LogbookErrorCode.PARAMETER_BOUNDS_INVALID);
    }

    @Test
    void commandAuditImmutabilityMapsToConflict() {
        UUID commandId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by, reason,
                    status, created_at, origin_type)
                VALUES (?, 'INDORE', 'LINE-01', 'VALVE_101_POS', '1', 'admin', 'parity',
                    'VALIDATED_DISPATCHED', now(), 'OPERATOR')
                """,
                commandId);
        DataAccessException ex = catchSql(
                () -> jdbc.update("UPDATE command_audit_logs SET site_id = 'PUNE' WHERE command_id = ?", commandId));
        ResponseEntity<?> response = commandExceptionHandler.handleDataAccess(ex);
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        var body = objectMapper.valueToTree(response.getBody());
        assertThat(body.path("code").asText()).isEqualTo(CommandErrorCode.COMMAND_AUDIT_IMMUTABLE);
        assertThat(body.path("commandId").isNull()).isTrue();
        assertThat(body.path("message").asText()).isEqualTo("Command audit record is immutable");
        assertThat(body.toString()).doesNotContain("identity columns are immutable");
    }

    @Test
    void logbookReadingImmutabilityWithoutGucKeepsMappedConflict() {
        UUID equipmentId = UUID.randomUUID();
        UUID readingId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO logbook_equipment (
                    id, site_id, line_id, business_id, qr_token, active, created_at, updated_at)
                VALUES (?, 'INDORE', 'LINE-01', ?, ?, true, now(), now())
                """,
                equipmentId,
                "EQ-" + equipmentId,
                UUID.randomUUID());
        jdbc.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, adhoc_name, value_text, recorded_by, recorded_at, idempotency_key)
                VALUES (?, 'INDORE', 'LINE-01', ?, 'parity', '1', 'admin', now(), ?)
                """,
                readingId,
                equipmentId,
                "idem-" + readingId);
        DataAccessException ex = catchSql(
                () -> jdbc.update("UPDATE logbook_reading SET value_text = 'tampered' WHERE id = ?", readingId));
        ResponseEntity<?> response = logbookExceptionHandler.handleDataAccess(
                ex, new MockHttpServletRequest(), new MockHttpServletResponse());
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(objectMapper.valueToTree(response.getBody()).path("code").asText())
                .isEqualTo(LogbookErrorCode.VALIDATION_FAILED);
        assertThat(objectMapper.valueToTree(response.getBody()).path("message").asText())
                .doesNotContain("stationshift.reading_correction");
    }

    @Test
    void queryTimeoutReturnsJson503AndResetsUncommittedDownloads() throws Exception {
        DataAccessException timeout = queryTimeout();

        ResponseEntity<?> ingestion = ingestionExceptionHandler.handleDataAccess(timeout, new MockHttpServletRequest());
        assertThat(ingestion.getStatusCode().value()).isEqualTo(503);
        assertThat(ingestion.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(objectMapper.valueToTree(ingestion.getBody()).path("code").asText())
                .isEqualTo(IngestionErrorCode.QUERY_TIMEOUT);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse uncommitted = new MockHttpServletResponse();
        uncommitted.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"report.csv\"");
        uncommitted.setContentType("text/csv; charset=utf-8");
        uncommitted.getOutputStream().write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        uncommitted.getOutputStream().write("col\n".getBytes(StandardCharsets.UTF_8));
        ResponseEntity<?> report = reportExceptionHandler.handleDataAccess(timeout, request, uncommitted);
        assertThat(report.getStatusCode().value()).isEqualTo(503);
        assertThat(report.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(objectMapper.valueToTree(report.getBody()).path("code").asText())
                .isEqualTo(ReportErrorCode.QUERY_TIMEOUT);
        assertThat(uncommitted.getHeader(HttpHeaders.CONTENT_DISPOSITION)).isNull();
        assertThat(uncommitted.getContentAsByteArray()).isEmpty();

        MockHttpServletResponse committed = new MockHttpServletResponse();
        committed.setContentType("text/csv; charset=utf-8");
        committed.getOutputStream().write("partial,csv\n".getBytes(StandardCharsets.UTF_8));
        committed.flushBuffer();
        assertThat(committed.isCommitted()).isTrue();
        assertThatThrownBy(() -> reportExceptionHandler.handleDataAccess(timeout, request, committed))
                .isSameAs(timeout);
        assertThat(committed.getContentAsString()).isEqualTo("partial,csv\n");
        assertThat(committed.getContentAsString()).doesNotContain("QUERY_TIMEOUT");

        MockHttpServletResponse logbookCommitted = new MockHttpServletResponse();
        logbookCommitted.getOutputStream().write("partial,csv\n".getBytes(StandardCharsets.UTF_8));
        logbookCommitted.flushBuffer();
        assertThatThrownBy(() -> logbookExceptionHandler.handleDataAccess(timeout, request, logbookCommitted))
                .isSameAs(timeout);
        assertThat(logbookCommitted.getContentAsString()).doesNotContain("QUERY_TIMEOUT");
    }

    private DataAccessException queryTimeout() {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT set_config('statement_timeout', '1ms', true)", String.class);
                jdbc.execute("SELECT pg_sleep(1)");
            });
            throw new AssertionError("expected statement_timeout");
        } catch (DataAccessException ex) {
            return ex;
        }
    }

    private static DataAccessException catchSql(Runnable action) {
        try {
            action.run();
            throw new AssertionError("expected SQL failure");
        } catch (DataAccessException ex) {
            return ex;
        }
    }

    private static TagMappingRequest tagRequest(String siteId, String lineId, String tagCode) {
        return new TagMappingRequest(
                siteId,
                lineId,
                tagCode,
                "Test tag " + tagCode,
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=9001",
                TagDataType.FLOAT,
                "C",
                false,
                null,
                null,
                0.2,
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                RegistryLifecycle.DRAFT);
    }
}

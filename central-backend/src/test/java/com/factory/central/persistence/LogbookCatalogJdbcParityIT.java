package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-PERSIST-08")
class LogbookCatalogJdbcParityIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private LogbookEquipmentRepository equipmentRepository;

    @Autowired
    private LogbookParameterRepository parameterRepository;

    @Autowired
    private LogbookReadingJdbcRepository readingJdbcRepository;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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
    void upsertPreservesQrToken() {
        UUID id = UUID.randomUUID();
        UUID originalQr = UUID.randomUUID();
        Instant now = Instant.now();
        String businessId = "EQ-UPSERT-" + id.toString().substring(0, 8);
        equipmentRepository.insert(
                new LogbookEquipment(id, "INDORE", "LINE-01", null, businessId, originalQr, now));
        UUID replacementQr = UUID.randomUUID();
        equipmentRepository.upsert(new LogbookEquipment(
                UUID.randomUUID(), "INDORE", "LINE-01", null, businessId, replacementQr, now.plusSeconds(1)));
        LogbookEquipment stored = equipmentRepository.findById(id).orElseThrow();
        assertThat(stored.getQrToken()).isEqualTo(originalQr);
        assertThat(stored.getQrToken()).isNotEqualTo(replacementQr);
    }

    @Test
    void adminDuplicateBusinessIdMapsTo23505() {
        UUID firstId = UUID.randomUUID();
        String businessId = "EQ-DUP-" + firstId.toString().substring(0, 8);
        Instant now = Instant.now();
        equipmentRepository.insert(
                new LogbookEquipment(firstId, "INDORE", "LINE-01", null, businessId, UUID.randomUUID(), now));
        assertThatThrownBy(() -> equipmentRepository.insert(new LogbookEquipment(
                        UUID.randomUUID(), "INDORE", "LINE-01", null, businessId, UUID.randomUUID(), now)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> {
                    Throwable cause = ex;
                    String sqlState = null;
                    while (cause != null) {
                        if (cause instanceof SQLException sql) {
                            sqlState = sql.getSQLState();
                            break;
                        }
                        cause = cause.getCause();
                    }
                    assertThat(sqlState).isEqualTo("23505");
                });
    }

    @Test
    void correctionApproveEnablesGucThenClears() throws Exception {
        UUID readingId = seedReading("operator@factory.com");
        UUID requestId = createCorrection(readingId, "UPDATE", "12.5", "approve guc");
        mockMvc.perform(post("/api/logbook/admin/correction-requests/" + requestId + "/approve")
                        .cookie(adminCookie))
                .andExpect(status().isOk());
        String value = jdbcTemplate.queryForObject(
                "SELECT current_setting(?, true)", String.class, "stationshift.reading_correction");
        assertThat(value == null || value.isBlank() || "off".equalsIgnoreCase(value)).isTrue();
        assertIsolatedPoolCleared();
        Integer snapshots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM logbook_reading_correction WHERE request_id = ?", Integer.class, requestId);
        assertThat(snapshots).isEqualTo(1);
    }

    @Test
    void deleteCorrectionKeepsSnapshotAndRemovesReading() throws Exception {
        UUID readingId = seedReading("operator@factory.com");
        UUID requestId = createCorrection(readingId, "DELETE", null, "delete reading");
        mockMvc.perform(post("/api/logbook/admin/correction-requests/" + requestId + "/approve")
                        .cookie(adminCookie))
                .andExpect(status().isOk());
        Integer readings = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM logbook_reading WHERE id = ?", Integer.class, readingId);
        Integer snapshots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM logbook_reading_correction WHERE request_id = ?", Integer.class, requestId);
        assertThat(readings).isZero();
        assertThat(snapshots).isEqualTo(1);
    }

    private UUID seedReading(String recordedBy) {
        UUID equipmentId = UUID.randomUUID();
        UUID parameterId = UUID.randomUUID();
        UUID readingId = UUID.randomUUID();
        Instant now = Instant.now();
        equipmentRepository.insert(new LogbookEquipment(
                equipmentId,
                "INDORE",
                "LINE-01",
                null,
                "EQ-CORR-" + equipmentId.toString().substring(0, 8),
                UUID.randomUUID(),
                now));
        parameterRepository.insert(new LogbookParameter(parameterId, equipmentId, "Temp", "C", 0d, 100d, now));
        readingJdbcRepository.insertReading(
                readingId,
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                null,
                null,
                "10.0",
                10.0d,
                recordedBy,
                now,
                null,
                null,
                "idem-" + readingId);
        return readingId;
    }

    private UUID createCorrection(UUID readingId, String action, String proposed, String reason) throws Exception {
        String proposedJson = proposed == null ? "null" : "\"" + proposed + "\"";
        MvcResult result = mockMvc.perform(post("/api/logbook/correction-requests")
                        .cookie(operatorCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"%s","proposedValueText":%s,"reason":"%s"}
                                """
                                        .formatted(readingId, action, proposedJson, reason)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(body.get("id").asText());
    }

    private void assertIsolatedPoolCleared() throws Exception {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        config.setUsername(postgres.getUsername());
        config.setPassword(postgres.getPassword());
        config.setMaximumPoolSize(1);
        try (HikariDataSource ds = new HikariDataSource(config);
                Connection conn = ds.getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT current_setting(?, true)")) {
            ps.setString(1, "stationshift.reading_correction");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                String value = rs.getString(1);
                assertThat(value == null || value.isBlank() || "off".equalsIgnoreCase(value)).isTrue();
            }
        }
    }
}

package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.command.CommandAuditJdbcRepository;
import com.factory.central.command.CommandAuditLog;
import com.factory.central.command.CommandStatus;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest(properties = {"app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-PERSIST-08")
class CommandAuditJdbcParityIT {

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
        registry.add("app.mqtt.client-id", () -> "central-backend-audit-parity-it-" + UUID.randomUUID());
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private CommandAuditJdbcRepository commandAuditJdbcRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    private Cookie adminCookie;

    @BeforeEach
    void login() throws Exception {
        adminCookie = AuthTestSupport.adminSession(mockMvc);
    }

    @Test
    void insertThenCasAckUpdatesOneRow() {
        UUID commandId = insertDispatched();
        int rows = commandAuditJdbcRepository.transitionFromDispatched(
                commandId, CommandStatus.ACKED.asString(), "55", null, Instant.now());
        assertThat(rows).isEqualTo(1);
        assertThat(commandAuditJdbcRepository.findByCommandId(commandId))
                .isPresent()
                .get()
                .extracting(CommandAuditLog::getStatus)
                .isEqualTo(CommandStatus.ACKED);
    }

    @Test
    void secondAckCasUpdatesZeroRows() {
        UUID commandId = insertDispatched();
        assertThat(commandAuditJdbcRepository.transitionFromDispatched(
                        commandId, CommandStatus.ACKED.asString(), "55", null, Instant.now()))
                .isEqualTo(1);
        assertThat(commandAuditJdbcRepository.transitionFromDispatched(
                        commandId, CommandStatus.ACKED.asString(), "55", null, Instant.now()))
                .isEqualTo(0);
    }

    @Test
    void provenanceSiteIdUpdateIsRejectedByTrigger() {
        UUID commandId = insertDispatched();
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "UPDATE command_audit_logs SET site_id = ? WHERE command_id = ?", "OTHER", commandId))
                .isInstanceOf(DataAccessException.class);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT site_id FROM command_audit_logs WHERE command_id = ?", String.class, commandId))
                .isEqualTo("INDORE");
    }

    @Test
    void filteredAuditJsonViaMockMvc() throws Exception {
        UUID commandId = insertDispatched();
        mockMvc.perform(get("/api/commands/audit")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("tagCode", "VALVE_101_POS")
                        .param("status", "VALIDATED_DISPATCHED")
                        .param("page", "0")
                        .param("size", "20")
                        .cookie(adminCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[?(@.commandId=='" + commandId + "')]").exists())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    private UUID insertDispatched() {
        UUID commandId = UUID.randomUUID();
        commandAuditJdbcRepository.insert(new CommandAuditLog(
                commandId,
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                "55",
                "2",
                "operator@factory.com",
                "parity insert",
                CommandStatus.VALIDATED_DISPATCHED,
                null,
                Instant.now()));
        return commandId;
    }
}

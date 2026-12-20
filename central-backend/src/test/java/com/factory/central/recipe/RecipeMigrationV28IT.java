package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@Testcontainers
@Tag("SF-M6R")
class RecipeMigrationV28IT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired private JdbcTemplate jdbc;

    @Test
    void flywayLatestIs30() {
        String latest = jdbc.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success = true AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1",
                String.class);
        assertThat(latest).isEqualTo("30");
    }

    @Test
    void preinsertedAuditRowsRemainReadable() {
        UUID id = UUID.randomUUID();
        insertAudit(id, "ACKED");
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs WHERE command_id = ?", Integer.class, id);
        assertThat(count).isEqualTo(1);
        jdbc.execute("ALTER TABLE command_audit_logs DISABLE TRIGGER trg_command_audit_logs_immutable");
        try {
            jdbc.update("DELETE FROM command_audit_logs WHERE command_id = ?", id);
        } finally {
            jdbc.execute("ALTER TABLE command_audit_logs ENABLE TRIGGER trg_command_audit_logs_immutable");
        }
    }

    @Test
    void identityAndProvenanceUpdatesRaise() {
        UUID id = UUID.randomUUID();
        insertAudit(id, "VALIDATED_DISPATCHED");
        assertThatThrownBy(() -> jdbc.update("UPDATE command_audit_logs SET tag_code = 'X' WHERE command_id = ?", id))
                .isInstanceOf(DataAccessException.class);
        cleanup(id);
    }

    @Test
    void recipeIdTamperBlocked() {
        UUID id = UUID.randomUUID();
        insertAudit(id, "VALIDATED_DISPATCHED");
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE command_audit_logs SET recipe_id = ? WHERE command_id = ?", UUID.randomUUID(), id))
                .isInstanceOf(DataAccessException.class);
        cleanup(id);
    }

    @Test
    void originTypeMutationBlocked() {
        UUID id = UUID.randomUUID();
        insertAudit(id, "VALIDATED_DISPATCHED");
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE command_audit_logs SET origin_type = 'RECIPE_AUTO' WHERE command_id = ?", id))
                .isInstanceOf(DataAccessException.class);
        cleanup(id);
    }

    @Test
    void terminalRowsCannotChangeStatus() {
        UUID id = UUID.randomUUID();
        insertAudit(id, "ACKED");
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE command_audit_logs SET status = 'TIMEOUT' WHERE command_id = ?", id))
                .isInstanceOf(DataAccessException.class);
        cleanup(id);
    }

    private void insertAudit(UUID id, String status) {
        jdbc.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by, reason, status, created_at, origin_type)
                VALUES (?, 'INDORE', 'LINE-01', 'VALVE_101_POS', '10', 'tester', 'seed', ?, now(), 'OPERATOR')
                """,
                id,
                status);
    }

    private void cleanup(UUID id) {
        jdbc.execute("ALTER TABLE command_audit_logs DISABLE TRIGGER trg_command_audit_logs_immutable");
        try {
            jdbc.update("DELETE FROM command_audit_logs WHERE command_id = ?", id);
        } finally {
            jdbc.execute("ALTER TABLE command_audit_logs ENABLE TRIGGER trg_command_audit_logs_immutable");
        }
    }
}

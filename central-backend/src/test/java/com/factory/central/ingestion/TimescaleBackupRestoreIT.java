package com.factory.central.ingestion;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@Testcontainers
@Tag("OPS-M45-04")
class TimescaleBackupRestoreIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void pgDumpCustomFormatRestoresHypertableAndAuditRows() throws Exception {
        UUID commandId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by,
                    reason, status, created_at
                ) VALUES (?, 'INDORE', 'LINE-01', 'REACTOR_TEMP_C', '50', 'operator', 'test',
                    'REJECTED_VALIDATION', ?)
                """,
                commandId,
                OffsetDateTime.now(ZoneOffset.UTC));
        jdbcTemplate.update(
                """
                INSERT INTO telemetry_history
                    (time, site_id, line_id, tag_code, numeric_value, quality)
                VALUES (?, 'INDORE', 'LINE-01', 'REACTOR_TEMP_C', 42.0, 'GOOD')
                """,
                OffsetDateTime.parse("2026-11-29T10:00:00Z"));

        String dumpPath = "/tmp/sf-backup-" + UUID.randomUUID() + ".dump";
        postgres.execInContainer(
                "sh",
                "-c",
                "PGPASSWORD=smartfactory pg_dump -U smartfactory -d smart_factory -Fc -Z 6 -f " + dumpPath);
        postgres.execInContainer(
                "sh", "-c", "PGPASSWORD=smartfactory psql -U smartfactory -d postgres -c "
                        + "\"DROP DATABASE IF EXISTS smart_factory_restore_test\"");
        postgres.execInContainer(
                "sh", "-c", "PGPASSWORD=smartfactory psql -U smartfactory -d postgres -c "
                        + "\"CREATE DATABASE smart_factory_restore_test\"");
        postgres.execInContainer(
                "sh",
                "-c",
                "PGPASSWORD=smartfactory psql -U smartfactory -d smart_factory_restore_test -c "
                        + "\"CREATE EXTENSION IF NOT EXISTS timescaledb CASCADE\"");
        postgres.execInContainer(
                "sh",
                "-c",
                "PGPASSWORD=smartfactory psql -U smartfactory -d smart_factory_restore_test -c "
                        + "SELECT timescaledb_pre_restore()");
        postgres.execInContainer(
                "sh",
                "-c",
                "PGPASSWORD=smartfactory pg_restore --no-owner --no-privileges --exit-on-error "
                        + "-U smartfactory -d smart_factory_restore_test "
                        + dumpPath);
        postgres.execInContainer(
                "sh",
                "-c",
                "PGPASSWORD=smartfactory psql -U smartfactory -d smart_factory_restore_test -c "
                        + "SELECT timescaledb_post_restore()");

        try (Connection conn = DriverManager.getConnection(
                postgres.getJdbcUrl().replace("/smart_factory", "/smart_factory_restore_test"),
                postgres.getUsername(),
                postgres.getPassword());
                Statement stmt = conn.createStatement()) {
            var rs = stmt.executeQuery("SELECT COUNT(*) FROM telemetry_history");
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
            rs = stmt.executeQuery(
                    "SELECT COUNT(*) FROM command_audit_logs WHERE command_id = '" + commandId + "'");
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
            rs = stmt.executeQuery(
                    """
                    SELECT COUNT(*) FROM timescaledb_information.jobs
                    WHERE hypertable_name = 'telemetry_history'
                      AND proc_name IN ('policy_compression','policy_retention')
                    """);
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(2);
        }
    }
}
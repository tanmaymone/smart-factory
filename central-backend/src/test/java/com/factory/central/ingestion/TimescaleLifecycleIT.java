package com.factory.central.ingestion;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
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
@Tag("SF-M45-01")
class TimescaleLifecycleIT {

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
    void compressionAndRetentionPoliciesActiveOnlyOnTelemetryHistory() throws Exception {
        Integer hypertables =
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM timescaledb_information.hypertables WHERE hypertable_name = 'telemetry_history'",
                        Integer.class);
        assertThat(hypertables).isEqualTo(1);

        try (Connection conn = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement stmt = conn.createStatement();
                ResultSet rs =
                        stmt.executeQuery(
                                """
                                SELECT time_interval
                                FROM timescaledb_information.dimensions
                                WHERE hypertable_name = 'telemetry_history'
                                  AND dimension_type = 'Time'
                                """)) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo("1 day");
        }

        Integer compressionJobs =
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*) FROM timescaledb_information.jobs
                        WHERE hypertable_name = 'telemetry_history'
                          AND proc_name = 'policy_compression'
                          AND scheduled = true
                        """,
                        Integer.class);
        assertThat(compressionJobs).isEqualTo(1);

        Integer retentionJobs =
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*) FROM timescaledb_information.jobs
                        WHERE hypertable_name = 'telemetry_history'
                          AND proc_name = 'policy_retention'
                          AND scheduled = true
                        """,
                        Integer.class);
        assertThat(retentionJobs).isEqualTo(1);

        Integer auditHypertables =
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*) FROM timescaledb_information.hypertables
                        WHERE hypertable_name IN ('command_audit_logs','sites','lines','tag_mappings','actors')
                        """,
                        Integer.class);
        assertThat(auditHypertables).isZero();

        jdbcTemplate.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by,
                    reason, status, created_at
                ) VALUES (
                    'a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11', 'INDORE', 'LINE-01', 'VALVE_101_POS',
                    '50', 'operator', 'test', 'REJECTED_VALIDATION', NOW()
                )
                """);
        assertThatThrownBy(() ->
                        jdbcTemplate.update(
                                "DELETE FROM command_audit_logs WHERE command_id = 'a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11'"))
                .hasMessageContaining("append-only");
    }
}
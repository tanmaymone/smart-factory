package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.hmi.persistence.HmiJdbcRepository;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository;
import com.factory.central.report.persistence.ReportJdbcRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        properties = {
            "app.mqtt.broker-url=tcp://127.0.0.1:1",
            "app.scheduling.enabled=false"
        })
@Testcontainers
@Tag("SF-PERSIST-02")
class TransactionLocalGucIT {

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
    }

    @Autowired
    private LogbookCorrectionJdbcRepository correctionJdbcRepository;

    @Autowired
    private HmiJdbcRepository hmiJdbcRepository;

    @Autowired
    private ReportJdbcRepository reportJdbcRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void statementTimeoutAbortsPgSleep() {
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject(
                            "SELECT set_config(?, ?, true)", String.class, "statement_timeout", "1ms");
                    jdbcTemplate.execute("SELECT pg_sleep(1)");
                }))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void statementTimeoutClearedAfterCommit() throws Exception {
        assertStatementTimeoutCleared(true);
    }

    @Test
    void statementTimeoutClearedAfterRollback() throws Exception {
        assertStatementTimeoutCleared(false);
    }

    @Test
    void readingCorrectionClearedAfterApproveCommit() {
        transactionTemplate.executeWithoutResult(status -> correctionJdbcRepository.enableReadingCorrectionFlag());
        assertSpringPoolSettingCleared("stationshift.reading_correction");
        assertIsolatedPoolCleared("stationshift.reading_correction", true);
    }

    @Test
    void readingCorrectionClearedAfterRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            correctionJdbcRepository.enableReadingCorrectionFlag();
            status.setRollbackOnly();
        });
        assertSpringPoolSettingCleared("stationshift.reading_correction");
        assertIsolatedPoolCleared("stationshift.reading_correction", false);
    }

    @Test
    void hmiScopeDeleteClearedAfterCommit() {
        transactionTemplate.executeWithoutResult(status -> hmiJdbcRepository.enableScopeDelete());
        assertSpringPoolSettingCleared("smartfactory.hmi_scope_delete");
        assertIsolatedPoolCleared("smartfactory.hmi_scope_delete", true);
    }

    @Test
    void hmiScopeDeleteClearedAfterRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            hmiJdbcRepository.enableScopeDelete();
            status.setRollbackOnly();
        });
        assertSpringPoolSettingCleared("smartfactory.hmi_scope_delete");
        assertIsolatedPoolCleared("smartfactory.hmi_scope_delete", false);
    }

    @Test
    void reportScopeDeleteClearedAfterCommit() {
        transactionTemplate.executeWithoutResult(status -> reportJdbcRepository.enableScopeDelete());
        assertSpringPoolSettingCleared("smartfactory.report_scope_delete");
        assertIsolatedPoolCleared("smartfactory.report_scope_delete", true);
    }

    @Test
    void reportScopeDeleteClearedAfterRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            reportJdbcRepository.enableScopeDelete();
            status.setRollbackOnly();
        });
        assertSpringPoolSettingCleared("smartfactory.report_scope_delete");
        assertIsolatedPoolCleared("smartfactory.report_scope_delete", false);
    }

    @Test
    void setConfigWithoutTransactionFailsClosed() {
        assertThatThrownBy(correctionJdbcRepository::enableReadingCorrectionFlag)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active transaction");
        assertThatThrownBy(hmiJdbcRepository::enableScopeDelete)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active transaction");
        assertThatThrownBy(reportJdbcRepository::enableScopeDelete)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("active transaction");
    }

    private void assertStatementTimeoutCleared(boolean commit) throws Exception {
        HikariConfig config = isolatedPoolConfig();
        try (HikariDataSource ds = new HikariDataSource(config)) {
            try (Connection conn = ds.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement ps =
                        conn.prepareStatement("SELECT set_config('statement_timeout', '30s', true)")) {
                    ps.execute();
                }
                if (commit) {
                    conn.commit();
                } else {
                    conn.rollback();
                }
            }
            try (Connection conn = ds.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement("SHOW statement_timeout");
                        ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    String value = rs.getString(1);
                    assertThat(value == null || value.isBlank() || "0".equals(value) || "0ms".equals(value))
                            .as("statement_timeout on fresh pool checkout")
                            .isTrue();
                }
            }
        }
    }

    private void assertIsolatedPoolCleared(String setting, boolean commit) {
        HikariConfig config = isolatedPoolConfig();
        try (HikariDataSource ds = new HikariDataSource(config)) {
            try (Connection conn = ds.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement("SELECT set_config(?, 'on', true)")) {
                    ps.setString(1, setting);
                    ps.execute();
                }
                if (commit) {
                    conn.commit();
                } else {
                    conn.rollback();
                }
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            try (Connection conn = ds.getConnection()) {
                String value;
                try (PreparedStatement ps = conn.prepareStatement("SELECT current_setting(?, true)")) {
                    ps.setString(1, setting);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        value = rs.getString(1);
                    }
                }
                assertThat(value == null || value.isBlank() || "off".equalsIgnoreCase(value))
                        .as(setting + " on fresh pool checkout")
                        .isTrue();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    private void assertSpringPoolSettingCleared(String setting) {
        String value = jdbcTemplate.queryForObject("SELECT current_setting(?, true)", String.class, setting);
        assertThat(value == null || value.isBlank() || "off".equalsIgnoreCase(value)).isTrue();
    }

    private static HikariConfig isolatedPoolConfig() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        config.setUsername(postgres.getUsername());
        config.setPassword(postgres.getPassword());
        config.setMaximumPoolSize(1);
        return config;
    }
}

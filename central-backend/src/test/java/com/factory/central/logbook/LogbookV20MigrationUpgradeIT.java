package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.f4b6a3.uuid.UuidCreator;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Verifies V20 upgrades a V19 database that already contains catalog readings and correction rows.
 */
@Testcontainers
@Tag("SF-M59")
class LogbookV20MigrationUpgradeIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @Test
    void v20MigratesPopulatedLogbookReadingAndCorrectionTables() {
        String url = JdbcUrls.forTestDataSource(postgres.getJdbcUrl());
        String user = postgres.getUsername();
        String password = postgres.getPassword();

        Flyway flywayToV19 = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .target("19")
                .load();
        flywayToV19.migrate();

        UUID areaId = UuidCreator.getTimeOrderedEpoch();
        UUID equipId = UuidCreator.getTimeOrderedEpoch();
        UUID paramId = UuidCreator.getTimeOrderedEpoch();
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        UUID correctionId = UuidCreator.getTimeOrderedEpoch();
        UUID requestId = UuidCreator.getTimeOrderedEpoch();
        UUID qrToken = UuidCreator.getTimeOrderedEpoch();
        Instant recordedAt = Instant.parse("2026-05-01T08:00:00Z");

        DriverManagerDataSource ds = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.update(
                """
                INSERT INTO sites (id, name, timezone, status) VALUES ('UPG-SITE', 'Upgrade Site', 'UTC', 'ONLINE')
                """);
        jdbc.update(
                """
                INSERT INTO lines (site_id, id, name, lifecycle)
                VALUES ('UPG-SITE', 'LINE-1', 'Line 1', 'ACTIVE')
                """);
        jdbc.update(
                "INSERT INTO logbook_area (id, site_id, line_id, name) VALUES (?, 'UPG-SITE', 'LINE-1', 'Area')",
                areaId);
        jdbc.update(
                """
                INSERT INTO logbook_equipment (id, site_id, line_id, area_id, business_id, qr_token, active)
                VALUES (?, 'UPG-SITE', 'LINE-1', ?, 'EQ-1', ?, true)
                """,
                equipId,
                areaId,
                qrToken);
        jdbc.update(
                """
                INSERT INTO logbook_parameter (id, equipment_id, name, unit, min_value, max_value, active)
                VALUES (?, ?, 'Steam', 'bar', 0, 20, true)
                """,
                paramId,
                equipId);
        jdbc.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, value_text, value_numeric,
                    recorded_by, recorded_at, idempotency_key)
                VALUES (?, 'UPG-SITE', 'LINE-1', ?, ?, '12.5', 12.5, 'op@factory.com', ?, 'seed-idemp')
                """,
                readingId,
                equipId,
                paramId,
                Timestamp.from(recordedAt));
        jdbc.update(
                """
                INSERT INTO logbook_reading_correction (
                    id, reading_id, action, request_id, equipment_id, parameter_id,
                    recorded_by, recorded_at, prior_value_text, prior_value_numeric,
                    new_value_text, new_value_numeric, corrected_by, corrected_at)
                VALUES (?, ?, 'UPDATE', ?, ?, ?, 'op@factory.com', ?, '12.5', 12.5, '13', 13,
                        'sup@factory.com', ?)
                """,
                correctionId,
                readingId,
                requestId,
                equipId,
                paramId,
                Timestamp.from(recordedAt),
                Timestamp.from(recordedAt.plusSeconds(60)));

        Flyway flywayLatest = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .load();
        flywayLatest.migrate();

        String identity = jdbc.queryForObject(
                "SELECT parameter_identity FROM logbook_reading WHERE id = ?", String.class, readingId);
        assertThat(identity).isEqualTo("p:" + paramId);

        Long readingCount = jdbc.queryForObject("SELECT COUNT(*) FROM logbook_reading", Long.class);
        Long correctionCount = jdbc.queryForObject("SELECT COUNT(*) FROM logbook_reading_correction", Long.class);
        assertThat(readingCount).isEqualTo(1L);
        assertThat(correctionCount).isEqualTo(1L);

        assertThat(jdbc.queryForObject(
                        "SELECT adhoc_name IS NULL AND adhoc_unit IS NULL FROM logbook_reading WHERE id = ?",
                        Boolean.class,
                        readingId))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT parameter_id FROM logbook_reading_correction WHERE id = ?",
                        UUID.class,
                        correctionId))
                .isEqualTo(paramId);
    }
}
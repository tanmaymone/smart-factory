package com.factory.central.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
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

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@Testcontainers
@Tag("SF-PERSIST-05")
class TimescaleLateReplayIT {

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
    private TelemetryHistoryRepository historyRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private LatestTagCache latestTagCache;

    @Test
    void containerImageIsPinnedPg16() {
        assertThat(TimescaleImages.IMAGE).isEqualTo("timescale/timescaledb:2.32.3-pg16");
    }

    @Test
    void lateReplayPersistsIntoCompressedChunk() {
        Instant eightDaysAgo = Instant.now().minus(8, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
        historyRepository.batchInsert(List.of(
                new TelemetryHistoryRow(eightDaysAgo, "INDORE", "LINE-01", "LATE_TAG", 1.0, null, null, "GOOD")));
        String chunk = jdbcTemplate.queryForObject(
                """
                SELECT format('%I.%I', chunk_schema, chunk_name)
                  FROM timescaledb_information.chunks
                 WHERE hypertable_name = 'telemetry_history'
                 LIMIT 1
                """,
                String.class);
        if (chunk != null && !chunk.isBlank()) {
            jdbcTemplate.execute("SELECT compress_chunk('" + chunk + "'::regclass)");
        }
        Instant late = eightDaysAgo.plus(1, ChronoUnit.HOURS);
        historyRepository.batchInsert(
                List.of(new TelemetryHistoryRow(late, "INDORE", "LINE-01", "LATE_TAG", 2.0, null, null, "GOOD")));
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM telemetry_history
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'LATE_TAG'
                """,
                Integer.class);
        assertThat(count).isGreaterThanOrEqualTo(2);
    }

    @Test
    void lateReplayDoesNotRegressLatestTagCache() {
        Instant newer = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant older = newer.minus(8, ChronoUnit.DAYS);
        latestTagCache.put(LatestTagState.initial(
                "INDORE", "LINE-01", "CACHE_TAG", 99.0, "GOOD", newer, AlarmSeverity.NONE, null));
        historyRepository.batchInsert(List.of(
                new TelemetryHistoryRow(older, "INDORE", "LINE-01", "CACHE_TAG", 1.0, null, null, "GOOD")));
        Optional<LatestTagState> cached = latestTagCache.get("INDORE", "LINE-01", "CACHE_TAG");
        assertThat(cached).isPresent();
        assertThat(cached.get().value()).isEqualTo(99.0);
        assertThat(cached.get().timestamp()).isEqualTo(newer);
    }
}
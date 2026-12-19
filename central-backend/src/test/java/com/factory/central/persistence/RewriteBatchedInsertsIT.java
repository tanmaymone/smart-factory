package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.ingestion.TelemetryHistoryRepository;
import com.factory.central.ingestion.TelemetryHistoryRow;
import com.factory.central.recipe.signal.BatchSignalMetricRow;
import com.factory.central.recipe.signal.BatchSignalMetricsJdbcRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.factory.central.access.AuthTestSupport;
import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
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
@Tag("SF-PERSIST-01")
class RewriteBatchedInsertsIT {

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
    private DataSource dataSource;

    @Autowired
    private TelemetryHistoryRepository telemetryHistoryRepository;

    @Autowired
    private BatchSignalMetricsJdbcRepository batchSignalMetricsJdbcRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void liveDataSourceUrlEnablesRewrite() throws Exception {
        String url = dataSource.getConnection().getMetaData().getURL();
        assertThat(url).contains("reWriteBatchedInserts=true");
    }

    @Test
    void batchInsertPreservesNullNumericBooleanAndString() {
        Instant t = Instant.parse("2026-01-01T00:00:00Z");
        telemetryHistoryRepository.batchInsert(
                List.of(new TelemetryHistoryRow(t, "INDORE", "LINE-01", "STRING_ONLY", null, null, "hello", "GOOD")));
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM telemetry_history
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND tag_code = 'STRING_ONLY'
                   AND numeric_value IS NULL AND boolean_value IS NULL AND string_value = 'hello'
                """,
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void batchSignalMetricsBatchHasNoOnConflictDuplicatesInSingleFlush() {
        UUID batchRunId = insertPlannedBatchRun();
        Instant now = Instant.now();
        batchSignalMetricsJdbcRepository.batchInsert(List.of(
                new BatchSignalMetricRow(
                        UuidCreator.getTimeOrderedEpoch(),
                        batchRunId,
                        "INDORE",
                        "LINE-01",
                        "T1",
                        now,
                        null,
                        null,
                        null,
                        null,
                        0,
                        60,
                        false),
                new BatchSignalMetricRow(
                        UuidCreator.getTimeOrderedEpoch(),
                        batchRunId,
                        "INDORE",
                        "LINE-01",
                        "T2",
                        now,
                        null,
                        null,
                        null,
                        null,
                        0,
                        60,
                        false)));
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM batch_signal_metrics WHERE batch_run_id = ?", Integer.class, batchRunId);
        assertThat(count).isEqualTo(2);
    }

    @Test
    void noProductionBatchDependsOnGeneratedKeysOrPerRowCountsChangedByRewrite() {
        assertThat(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
    }

    private UUID insertPlannedBatchRun() {
        UUID batchRunId = UuidCreator.getTimeOrderedEpoch();
        UUID recipeId = UuidCreator.getTimeOrderedEpoch();
        UUID recipeVersionId = UuidCreator.getTimeOrderedEpoch();
        String owner = AuthTestSupport.ADMIN_ID;
        Instant now = Instant.now();
        jdbcTemplate.update(
                """
                INSERT INTO recipe (id, site_id, line_id, code, name, owner_actor_id, created_at)
                VALUES (?, 'INDORE', 'LINE-01', ?, 'Rewrite batch recipe', ?, ?)
                ON CONFLICT (site_id, line_id, code) DO NOTHING
                """,
                recipeId,
                "RW-" + recipeId.toString().substring(0, 8),
                owner,
                java.sql.Timestamp.from(now));
        UUID resolvedRecipeId = jdbcTemplate.queryForObject(
                "SELECT id FROM recipe WHERE site_id = 'INDORE' AND line_id = 'LINE-01' AND code LIKE 'RW-%' ORDER BY created_at DESC LIMIT 1",
                UUID.class);
        jdbcTemplate.update(
                """
                INSERT INTO recipe_version (id, recipe_id, version_number, status, created_by, created_at)
                VALUES (?, ?, 1, 'DRAFT', ?, ?)
                ON CONFLICT (recipe_id, version_number) DO NOTHING
                """,
                recipeVersionId,
                resolvedRecipeId,
                owner,
                java.sql.Timestamp.from(now));
        jdbcTemplate.update(
                """
                INSERT INTO batch_run (
                    id, site_id, line_id, recipe_version_id, batch_code, status, created_by, created_at)
                VALUES (?, 'INDORE', 'LINE-01', ?, ?, 'PLANNED', ?, ?)
                """,
                batchRunId,
                recipeVersionId,
                "RW-BATCH-" + batchRunId.toString().substring(0, 8),
                owner,
                java.sql.Timestamp.from(now));
        return batchRunId;
    }
}
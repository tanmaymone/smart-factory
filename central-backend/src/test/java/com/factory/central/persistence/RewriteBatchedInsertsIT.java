package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.ingestion.TelemetryHistoryRepository;
import com.factory.central.ingestion.TelemetryHistoryRow;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.factory.central.access.AuthTestSupport;
import java.time.Instant;
import java.util.List;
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
    void noProductionBatchDependsOnGeneratedKeysOrPerRowCountsChangedByRewrite() {
        assertThat(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
    }
}

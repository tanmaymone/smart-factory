package com.factory.central.ingestion;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.stream.StreamAtCapacityException;
import com.factory.central.stream.TelemetryStreamHub;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
@Tag("SF-M45-03")
class ObservabilityMetricsIT {

    private static Instant t0() {
        return Instant.now();
    }

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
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
    static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.mqtt.client-id", () -> "obs-it-" + UUID.randomUUID());
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EdgeHealthCache edgeHealthCache;

    @Autowired
    private EdgeHealthMetrics edgeHealthMetrics;

    @Autowired
    private TelemetryStreamHub streamHub;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void prometheusReportsEdgeIdleNotOfflineAndStreamCapacity() throws Exception {
        Instant now = t0();
        edgeHealthMetrics.registerSite("SITE_IDLE");
        edgeHealthCache.put(
                new EdgeHealthState(
                        "SITE_IDLE",
                        now,
                        now,
                        false,
                        "IDLE",
                        2L,
                        "OPC_UA",
                        "opc.tcp://localhost",
                        0,
                        10000,
                        0.0,
                        0L,
                        null));

        edgeHealthMetrics.registerSite("SITE_DOWN");
        edgeHealthCache.put(
                new EdgeHealthState(
                        "SITE_DOWN",
                        now.minusSeconds(45),
                        now.minusSeconds(45),
                        true,
                        "UP",
                        1L,
                        "OPC_UA",
                        "opc.tcp://localhost",
                        0,
                        null,
                        null,
                        0L,
                        null));

        String body =
                mockMvc.perform(get("/actuator/prometheus"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("edge_site_state{");
        assertThat(body).contains("site=\"SITE_IDLE\",status=\"IDLE\"");
        assertThat(body).contains("site=\"SITE_IDLE\",status=\"IDLE\"} 1.0");
        assertThat(body).contains("edge_site_offline{application=\"central-backend\",site=\"SITE_IDLE\"} 0.0");
        assertThat(body).contains("site=\"SITE_DOWN\",status=\"OFFLINE\"} 1.0");

        for (int i = 0; i < 40; i++) {
            try {
                streamHub.subscribe("INDORE", "LINE-01");
            } catch (StreamAtCapacityException ex) {
                break;
            }
        }
        assertThat(meterRegistry.find("stream.subscribers.rejected").counter()).isNotNull();

        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isNotFound());
    }
}
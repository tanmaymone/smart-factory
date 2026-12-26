package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
class RegistryJdbcParityIT {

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
        registry.add("app.mqtt.client-id", () -> "central-backend-registry-parity-it-" + UUID.randomUUID());
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TagMappingRepository tagMappingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Cookie adminCookie;

    @BeforeEach
    void login() throws Exception {
        adminCookie = AuthTestSupport.adminSession(mockMvc);
    }

    @Test
    void savepointBadBatchRowReturnsHttp200() throws Exception {
        String good = "BATCH_OK_" + suffix();
        String bad = "BATCH_BAD_" + suffix();
        String body =
                """
                {"tags":[
                  %s,
                  {
                    "siteId": "INDORE",
                    "lineId": "LINE-01",
                    "tagCode": "%s",
                    "description": "bad bounds",
                    "protocol": "OPC_UA",
                    "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                    "externalAddress": "ns=3;s=%s",
                    "dataType": "FLOAT",
                    "unit": "C",
                    "writable": true,
                    "minValue": 100.0,
                    "maxValue": 0.0,
                    "deadband": 0.2
                  }
                ]}
                """
                        .formatted(rowJson(good), bad, bad);
        mockMvc.perform(post("/api/registry/tags/batch")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
        Integer created = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tag_mappings WHERE site_id = ? AND tag_code = ?",
                Integer.class,
                "INDORE",
                good);
        Integer rejected = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tag_mappings WHERE site_id = ? AND tag_code = ?",
                Integer.class,
                "INDORE",
                bad);
        assertThat(created).isEqualTo(1);
        assertThat(rejected).isZero();
    }

    @Test
    void concurrentSameTagCodeRetrySucceedsWithinThreeAttempts() throws Exception {
        String tagCode = "RETRY_" + suffix();
        String body = "{\"tags\":[" + rowJson(tagCode) + "]}";
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> a = pool.submit(() -> mockMvc.perform(post("/api/registry/tags/batch")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            Future<Integer> b = pool.submit(() -> mockMvc.perform(post("/api/registry/tags/batch")
                            .cookie(adminCookie)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn()
                    .getResponse()
                    .getStatus());
            assertThat(a.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(b.get(15, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tag_mappings WHERE site_id = ? AND line_id = ? AND tag_code = ?",
                Integer.class,
                "INDORE",
                "LINE-01",
                tagCode);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void putMissingTagReturns404() throws Exception {
        mockMvc.perform(put("/api/registry/tags/" + UUID.randomUUID())
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(putBody("MISSING_" + suffix(), "missing")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAG_NOT_FOUND"));
    }

    @Test
    void putDuplicateTagCodeReturns409() throws Exception {
        String first = "DUP_A_" + suffix();
        String second = "DUP_B_" + suffix();
        UUID firstId = insertTag(first);
        insertTag(second);
        mockMvc.perform(put("/api/registry/tags/" + firstId)
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(putBody(second, "rename onto existing")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAG_CODE_EXISTS"));
    }

    @Test
    void labelOnlySiteUpdateDoesNotBumpRevision() throws Exception {
        int before = revision("INDORE");
        mockMvc.perform(put("/api/registry/sites/INDORE")
                        .cookie(adminCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"name":"Indore Plant","timezone":"Asia/Kolkata","siteLabel":"Label Only","lineLabel":"Line Label"}
                                """))
                .andExpect(status().isOk());
        assertThat(revision("INDORE")).isEqualTo(before);
    }

    private UUID insertTag(String tagCode) {
        UUID id = UUID.randomUUID();
        tagMappingRepository.insert(new TagMapping(
                id,
                "INDORE",
                "LINE-01",
                tagCode,
                tagCode,
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "ns=3;s=" + tagCode,
                TagDataType.FLOAT,
                "C",
                false,
                null,
                null,
                0.2,
                null,
                null,
                null,
                null,
                null));
        return id;
    }

    private int revision(String siteId) {
        Integer version = jdbcTemplate.queryForObject(
                "SELECT version FROM site_config_revisions WHERE site_id = ?", Integer.class, siteId);
        return version == null ? 0 : version;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private static String rowJson(String tagCode) {
        return """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "%s",
                  "description": "batch row",
                  "protocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                  "externalAddress": "ns=3;s=%s",
                  "dataType": "FLOAT",
                  "unit": "C",
                  "writable": false,
                  "deadband": 0.2
                }
                """
                .formatted(tagCode, tagCode);
    }

    private static String putBody(String tagCode, String description) {
        return """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "%s",
                  "description": "%s",
                  "protocol": "OPC_UA",
                  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                  "externalAddress": "ns=3;s=%s",
                  "dataType": "FLOAT",
                  "unit": "C",
                  "writable": false,
                  "deadband": 0.2
                }
                """
                .formatted(tagCode, description, tagCode);
    }
}

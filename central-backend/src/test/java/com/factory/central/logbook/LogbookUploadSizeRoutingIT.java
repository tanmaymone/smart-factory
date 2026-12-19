package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Path-aware {@code 413} mapping in {@link com.factory.central.logbook.web.LogbookExceptionHandler}
 * for Spring {@code MaxUploadSizeExceededException} (multipart limits above controller parsing).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M53")
class LogbookUploadSizeRoutingIT {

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
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc springMvc;
    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc adminMvc;

    @BeforeEach
    void setUp() throws Exception {
        adminMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.adminSession(springMvc));
    }

    @Test
    void sfM5304CatalogImportOversizeMultipartReturnsCatalogFileTooLarge() throws Exception {
        byte[] oversize = new byte[11 * 1024 * 1024];
        oversize[0] = 0x50;
        oversize[1] = 0x4B;
        MockMultipartFile file = new MockMultipartFile("file", "huge.xlsx", "application/vnd.ms-excel", oversize);
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("CATALOG_FILE_TOO_LARGE"));
    }

}
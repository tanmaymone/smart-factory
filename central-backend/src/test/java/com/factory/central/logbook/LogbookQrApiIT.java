package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M54")
class LogbookQrApiIT {

    private static final String PUBLIC_BASE = "https://sf.local";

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
        registry.add("app.logbook.public-base-url", () -> PUBLIC_BASE);
        registry.add("app.logbook.qr.batch-max-count", () -> "3");
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private MockMvc operatorMvc;
    private Cookie viewerCookie;
    private Cookie operatorCookie;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM logbook_parameter");
        jdbcTemplate.update("DELETE FROM logbook_equipment");
        jdbcTemplate.update("DELETE FROM logbook_area");

        Cookie adminCookie = AuthTestSupport.adminSession(springMvc);
        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, adminCookie);

        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "viewer-m54@factory.com",
                "Viewer",
                ActorRole.VIEWER,
                "viewer-m54");
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "operator-m54@factory.com",
                "Operator",
                ActorRole.OPERATOR,
                "operator-m54");
        viewerCookie = AuthTestSupport.login(springMvc, "viewer-m54@factory.com", "viewer-m54");
        operatorCookie = AuthTestSupport.login(springMvc, "operator-m54@factory.com", "operator-m54");
        viewerMvc = AuthTestSupport.secureMvc(webApplicationContext, viewerCookie);
        operatorMvc = AuthTestSupport.secureMvc(webApplicationContext, operatorCookie);

        seedMultiSiteCatalog();
    }

    @Test
    void sfM5401ByQrPngZipSiteScopeRbacAndValidation() throws Exception {
        UUID indoreQr = equipmentQrToken("INDORE", "LINE-01", "EQ-IND-1");
        UUID indoreEquipId = equipmentId("INDORE", "LINE-01", "EQ-IND-1");

        viewerMvc.perform(get("/api/logbook/equipment/by-qr/" + indoreQr))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteId").value("INDORE"))
                .andExpect(jsonPath("$.lineId").value("LINE-01"))
                .andExpect(jsonPath("$.businessId").value("EQ-IND-1"))
                .andExpect(jsonPath("$.qrUrl").value(PUBLIC_BASE + "/round/scan/" + indoreQr));

        MvcResult pngResult = adminMvc.perform(get("/api/logbook/admin/qr/" + indoreEquipId + ".png"))
                .andExpect(status().isOk())
                .andReturn();
        byte[] png = pngResult.getResponse().getContentAsByteArray();
        assertThat(png.length).isGreaterThan(100);
        assertThat(pngResult.getResponse().getContentType()).contains("image/png");
        String decoded = decodeQrFromPng(png);
        assertThat(decoded).isEqualTo(PUBLIC_BASE + "/round/scan/" + indoreQr);

        MvcResult zipResult = adminMvc.perform(get("/api/logbook/admin/qr/batch")
                        .param("siteId", "INDORE")
                        .param("area", "Boiler"))
                .andExpect(status().isOk())
                .andReturn();
        List<ZipPngEntry> entries = readZipPngs(zipResult.getResponse().getContentAsByteArray());
        assertThat(entries).hasSize(2);
        Set<String> businessIds = new HashSet<>();
        for (ZipPngEntry entry : entries) {
            businessIds.add(entry.decodedText());
            assertThat(entry.decodedText()).startsWith(PUBLIC_BASE + "/round/scan/");
            assertThat(entry.decodedText()).doesNotContain("EQ-PUN-1");
            assertThat(entry.name()).startsWith("LINE-01/Boiler/");
            assertThat(entry.name()).endsWith(".png");
            assertThat(entry.name()).doesNotContain("Cooling");
        }
        assertThat(businessIds).contains(
                PUBLIC_BASE + "/round/scan/" + equipmentQrToken("INDORE", "LINE-01", "EQ-IND-1"),
                PUBLIC_BASE + "/round/scan/" + equipmentQrToken("INDORE", "LINE-01", "EQ-IND-2"));

        adminMvc.perform(get("/api/logbook/admin/qr/batch")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        adminMvc.perform(get("/api/logbook/admin/qr/batch").param("siteId", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        importExtraIndoreEquipment();
        adminMvc.perform(get("/api/logbook/admin/qr/batch").param("siteId", "INDORE"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("QR_BATCH_LIMIT_EXCEEDED"));

        adminMvc.perform(get("/api/logbook/admin/qr/batch")
                        .param("siteId", "INDORE")
                        .param("area", "NoSuchArea"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("QR_BATCH_EMPTY"));

        viewerMvc.perform(get("/api/logbook/admin/qr/" + indoreEquipId + ".png")).andExpect(status().isForbidden());
        operatorMvc.perform(get("/api/logbook/admin/qr/batch").param("siteId", "INDORE"))
                .andExpect(status().isForbidden());

        adminMvc.perform(get("/api/logbook/admin/qr/" + UUID.randomUUID() + ".png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EQUIPMENT_NOT_FOUND"));
    }

    private void seedMultiSiteCatalog() throws Exception {
        MockMultipartFile indore = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-IND-1", "Boiler", "Steam pressure", "bar", "0", "20"},
                new String[] {"EQ-IND-2", "Boiler", "Feed flow", "m3/h", "0", "100"},
                new String[] {"EQ-IND-3", "Cooling", "Inlet temp", "C", "-5", "40"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(indore)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());

        MockMultipartFile pune = CatalogXlsxTestSupport.multipart(Collections.singletonList(
                new String[] {"EQ-PUN-1", "Boiler", "Steam pressure", "bar", "0", "20"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(pune)
                        .param("siteId", "PUNE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private void importExtraIndoreEquipment() throws Exception {
        MockMultipartFile extra = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-IND-4", "Cooling", "Outlet temp", "C", "0", "50"},
                new String[] {"EQ-IND-5", "Cooling", "Flow", "m3/h", "0", "10"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(extra)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private UUID equipmentQrToken(String siteId, String lineId, String businessId) throws Exception {
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment")
                        .param("siteId", siteId)
                        .param("lineId", lineId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        for (JsonNode row : body) {
            if (businessId.equals(row.get("businessId").asText())) {
                return UUID.fromString(row.get("qrToken").asText());
            }
        }
        throw new IllegalStateException("equipment not found: " + businessId);
    }

    private UUID equipmentId(String siteId, String lineId, String businessId) throws Exception {
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment")
                        .param("siteId", siteId)
                        .param("lineId", lineId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        for (JsonNode row : body) {
            if (businessId.equals(row.get("businessId").asText())) {
                return UUID.fromString(row.get("id").asText());
            }
        }
        throw new IllegalStateException("equipment not found: " + businessId);
    }

    private static String decodeQrFromPng(byte[] png) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
        return new MultiFormatReader().decode(bitmap).getText();
    }

    private static List<ZipPngEntry> readZipPngs(byte[] zipBytes) throws Exception {
        List<ZipPngEntry> out = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] data = zis.readAllBytes();
                String text = decodeQrFromPng(data);
                out.add(new ZipPngEntry(entry.getName(), text));
            }
        }
        return out;
    }

    private record ZipPngEntry(String name, String decodedText) {}
}
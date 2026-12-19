package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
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
@Tag("SF-M51")
class LogbookCatalogApiIT {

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
        registry.add("app.logbook.public-base-url", () -> "https://sf.local");
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LogbookEquipmentRepository equipmentRepository;

    @Autowired
    private LogbookParameterRepository parameterRepository;

    @Autowired
    private TagMappingRepository tagMappingRepository;

    @Autowired
    private LineRepository lineRepository;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private Cookie adminCookie;
    private Cookie viewerCookie;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM logbook_parameter");
        jdbcTemplate.update("DELETE FROM logbook_equipment");
        jdbcTemplate.update("DELETE FROM logbook_area");
        adminCookie = AuthTestSupport.adminSession(springMvc);
        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, adminCookie);
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                "viewer-m51@factory.com",
                "Viewer",
                ActorRole.VIEWER,
                "viewer-m51");
        viewerCookie = AuthTestSupport.login(springMvc, "viewer-m51@factory.com", "viewer-m51");
        viewerMvc = AuthTestSupport.secureMvc(webApplicationContext, viewerCookie);
    }

    @Test
    void sfM5101CatalogImportUpsertQrPreservationAndTagScope() throws Exception {
        importIndoreCatalog();
        UUID qrToken = extractFirstQrToken();
        MvcResult byQr = viewerMvc.perform(get("/api/logbook/equipment/by-qr/" + qrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteId").value("INDORE"))
                .andExpect(jsonPath("$.lineId").value("LINE-01"))
                .andExpect(jsonPath("$.qrUrl").value("https://sf.local/round/scan/" + qrToken))
                .andReturn();
        JsonNode first = objectMapper.readTree(byQr.getResponse().getContentAsString());
        UUID paramId = UUID.fromString(first.get("parameters").get(0).get("id").asText());

        lineRepository
                .findById(new LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.DRAFT);
                    lineRepository.save(line);
                });
        adminMvc.perform(get("/api/logbook/equipment/by-qr/" + qrToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LINE_NOT_ACTIVE"));

        lineRepository
                .findById(new LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.ACTIVE);
                    lineRepository.save(line);
                });

        MockMultipartFile reimport = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-100", "Boiler", "Steam pressure", "bar", "0", "20"},
                new String[] {"EQ-200", "Cooling", "Inlet temp", "C", "-5", "40"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(reimport)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipmentUpdated").value(2))
                .andExpect(jsonPath("$.equipmentCreated").value(0));

        adminMvc.perform(get("/api/logbook/equipment/by-qr/" + qrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrToken").value(qrToken.toString()));

        UUID puneTagId = seedPuneTag();
        adminMvc.perform(put("/api/logbook/admin/parameters/" + paramId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkedTagId\":\"" + puneTagId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LINKED_TAG_SCOPE_MISMATCH"));
    }

    @Test
    void sfM5103TagDeleteClearsLinkAndHardDelete() throws Exception {
        importIndoreCatalog();
        UUID qrToken = extractFirstQrToken();
        MvcResult equipment = adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = objectMapper.readTree(equipment.getResponse().getContentAsString());
        UUID equipmentId = UUID.fromString(list.get(0).get("id").asText());
        UUID param1 = UUID.fromString(list.get(0).get("parameters").get(0).get("id").asText());
        UUID param2 = UUID.fromString(list.get(0).get("parameters").get(1).get("id").asText());

        UUID tagId = seedIndoreTag();
        adminMvc.perform(put("/api/logbook/admin/parameters/" + param1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkedTagId\":\"" + tagId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedTagId").value(tagId.toString()));

        adminMvc.perform(delete("/api/registry/tags/" + tagId)).andExpect(status().isNoContent());

        adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].parameters[0].linkedTagId").isEmpty());

        adminMvc.perform(delete("/api/logbook/admin/parameters/" + param1)).andExpect(status().isNoContent());
        adminMvc.perform(delete("/api/logbook/admin/equipment/" + equipmentId)).andExpect(status().isNoContent());
        adminMvc.perform(get("/api/logbook/equipment/by-qr/" + qrToken)).andExpect(status().isNotFound());

        assertThat(parameterRepository.findById(param2)).isEmpty();
    }

    private void importIndoreCatalog() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-100", "Boiler", "Steam pressure", "bar", "0", "15"},
                new String[] {"EQ-100", "Boiler", "Feed flow", "m3/h", "0", "100"},
                new String[] {"EQ-200", "Cooling", "Inlet temp", "C", "0", "40"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipmentCreated").value(2))
                .andExpect(jsonPath("$.parametersCreated").value(3));
    }

    private UUID extractFirstQrToken() throws Exception {
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        return UUID.fromString(body.get(0).get("qrToken").asText());
    }

    private UUID seedPuneTag() {
        TagMapping tag = new TagMapping(
                UUID.randomUUID(),
                "PUNE",
                "LINE-01",
                "LOGBOOK_LINK_TAG",
                "link",
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1002",
                TagDataType.FLOAT,
                "bar",
                false,
                0.0,
                10.0,
                0.1,
                null,
                null,
                null,
                null,
                null,
                RegistryLifecycle.ACTIVE);
        return tagMappingRepository.save(tag).getId();
    }

    private UUID seedIndoreTag() {
        TagMapping tag = new TagMapping(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                "LOGBOOK_LINK_TAG_IN",
                "link",
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1002",
                TagDataType.FLOAT,
                "bar",
                false,
                0.0,
                10.0,
                0.1,
                null,
                null,
                null,
                null,
                null,
                RegistryLifecycle.ACTIVE);
        return tagMappingRepository.save(tag).getId();
    }
}
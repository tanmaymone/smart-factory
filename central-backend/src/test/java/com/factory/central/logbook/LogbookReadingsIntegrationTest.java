package com.factory.central.logbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.logbook.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.logbook.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.logbook.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.logbook.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.SiteStatus;
import com.factory.central.registry.Site;
import com.factory.central.registry.SiteRepository;
import com.factory.central.registry.Line;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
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
@Tag("SF-M52")
class LogbookReadingsIntegrationTest {

    private static final String OPERATOR_ID = "operator-m52@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m52";
    private static final String WEBAUTHN_ORIGIN = "http://localhost:3000";
    private static final String WEBAUTHN_RP_ID = "localhost";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    DockerImageName.parse("timescale/timescaledb:latest-pg16")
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
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.logbook.step-up.secret", () -> "01234567890123456789012345678901");
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private LogbookEquipmentRepository equipmentRepository;
    @Autowired private LogbookParameterRepository parameterRepository;
    @Autowired private SiteRepository siteRepository;
    @Autowired private LineRepository lineRepository;

    private MockMvc adminMvc;
    private MockMvc anonymousMvc;
    private RegistrationPayload operatorCredential;
    private UUID qrToken;
    private UUID equipmentId;
    private UUID paramNumericId;
    private UUID paramTextId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute((java.sql.Connection con) -> {
            boolean priorAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                try (var ps = con.prepareStatement(
                        "SELECT set_config('stationshift.reading_correction', 'on', true)")) {
                    ps.execute();
                }
                try (var st = con.createStatement()) {
                    st.executeUpdate("DELETE FROM logbook_reading");
                }
                con.commit();
            } catch (Exception ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(priorAutoCommit);
            }
            return null;
        });
        jdbcTemplate.update("DELETE FROM logbook_parameter");
        jdbcTemplate.update("DELETE FROM logbook_equipment");
        jdbcTemplate.update("DELETE FROM logbook_area");
        jdbcTemplate.update("DELETE FROM actor_webauthn_credentials");
        jdbcTemplate.update("DELETE FROM logbook_credential_enrollment_tokens");
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, OPERATOR_ID, "Operator", ActorRole.OPERATOR, OPERATOR_PASSWORD);
        adminMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.adminSession(springMvc));
        anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        operatorCredential = enrollOperatorCredential();
        importCatalog();
    }

    @Test
    void sfM5201FieldBiometricAuthAndStepUpEnforcement() throws Exception {
        FieldCookies cookies = fieldSignIn(1L, UvMode.REQUIRED);
        assertThat(cookies.session()).isNotNull();
        assertThat(cookies.stepUp()).isNotNull();
        assertThat(cookies.csrf()).isNotNull();
        springMvc.perform(get("/api/auth/me").cookie(cookies.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actorId").value(OPERATOR_ID));

        MockMvc opMvc = fieldMvc(cookies);
        opMvc.perform(post("/api/logbook/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"no-step-up","entries":[{"parameterId":"%s","valueText":"1"}]}
                                """
                                        .formatted(equipmentId, paramNumericId)))
                .andExpect(status().isCreated());

        MockMvc noStepUpMvc = AuthTestSupport.secureMvc(webApplicationContext, cookies.session());
        noStepUpMvc.perform(post("/api/logbook/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"no-step-2","entries":[{"parameterId":"%s","valueText":"2"}]}
                                """
                                        .formatted(equipmentId, paramNumericId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROUND_STEP_UP_REQUIRED"));
    }

    @Test
    void sfM5202ReadingsIngestCsrfIdempotencyAndReadApis() throws Exception {
        FieldCookies cookies = fieldSignIn(1L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);

        opMvc.perform(post("/api/logbook/readings")
                        .cookie(cookies.session(), cookies.stepUp())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"sub-json-1","entries":[{"parameterId":"%s","valueText":"42.5"},{"parameterId":"%s","valueText":"Normal"}]}
                                """
                                        .formatted(equipmentId, paramNumericId, paramTextId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));

        opMvc.perform(post("/api/logbook/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "sub-json-1")
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"sub-json-1","entries":[{"parameterId":"%s","valueText":"42.5"},{"parameterId":"%s","valueText":"Normal"}]}
                                """
                                        .formatted(equipmentId, paramNumericId, paramTextId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.insertedCount").value(2))
                .andExpect(jsonPath("$.deduplicatedCount").value(0));

        opMvc.perform(post("/api/logbook/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "sub-json-1")
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"sub-json-1","entries":[{"parameterId":"%s","valueText":"42.5"},{"parameterId":"%s","valueText":"Normal"}]}
                                """
                                        .formatted(equipmentId, paramNumericId, paramTextId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insertedCount").value(0))
                .andExpect(jsonPath("$.deduplicatedCount").value(2));

        Cookie viewerCookie = AuthTestSupport.login(springMvc, OPERATOR_ID, OPERATOR_PASSWORD);
        MockMvc viewerMvc = AuthTestSupport.secureMvc(webApplicationContext, viewerCookie);
        viewerMvc.perform(get("/api/logbook/readings/history").param("qrToken", qrToken.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].correctionRequestStatus").isEmpty());
    }

    @Test
    void sfM5203ImmutabilityTriggerAndHikariPoolIsolation() throws Exception {
        FieldCookies cookies = fieldSignIn(1L, UvMode.REQUIRED);
        insertOneReading(fieldMvc(cookies), cookies, "imm-1");
        UUID readingId = jdbcTemplate.queryForObject("SELECT id FROM logbook_reading LIMIT 1", UUID.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "UPDATE logbook_reading SET value_text = 'tampered' WHERE id = ?", readingId))
                .isInstanceOf(DataAccessException.class);

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(postgres.getJdbcUrl());
        config.setUsername(postgres.getUsername());
        config.setPassword(postgres.getPassword());
        config.setMaximumPoolSize(1);
        try (HikariDataSource ds = new HikariDataSource(config)) {
            try (Connection conn = ds.getConnection()) {
                conn.setAutoCommit(false);
                try (var ps =
                        conn.prepareStatement(
                                "SELECT set_config('stationshift.reading_correction', 'on', true)")) {
                    ps.execute();
                }
                conn.commit();
            }
            try (Connection conn = ds.getConnection()) {
                String setting;
                try (var ps = conn.prepareStatement("SELECT current_setting('stationshift.reading_correction', true)")) {
                    var rs = ps.executeQuery();
                    rs.next();
                    setting = rs.getString(1);
                }
                assertThat(setting == null || setting.isBlank()).isTrue();
            }
        }
    }

    @Test
    void sfM5204RetentionGuardAndCatalogDeleteDeactivation() throws Exception {
        ensureSiteLine("SITE-RET", "LINE-RET");
        importCatalogForSiteLine("SITE-RET", "LINE-RET", "EQ-RET", "P-RET");
        UUID retEquipmentId = equipmentRepository
                .findBySiteIdAndLineIdAndBusinessId("SITE-RET", "LINE-RET", "EQ-RET")
                .orElseThrow()
                .getId();
        UUID retParamId = parameterRepository
                .findByEquipmentIdAndName(retEquipmentId, "P-RET")
                .orElseThrow()
                .getId();
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading (
                  id, site_id, line_id, equipment_id, parameter_id, value_text, recorded_by, recorded_at, idempotency_key
                ) VALUES (?, 'SITE-RET', 'LINE-RET', ?, ?, '1', ?, now(), 'seed')
                """,
                UUID.randomUUID(),
                retEquipmentId,
                retParamId,
                OPERATOR_ID);

        lineRepository
                .findById(new LineId("SITE-RET", "LINE-RET"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.DRAFT);
                    lineRepository.save(line);
                });
        siteRepository.findById("SITE-RET").ifPresent(site -> {
            site.apply(site.getName(), site.getTimezone(), RegistryLifecycle.DRAFT, null, null);
            siteRepository.save(site);
        });

        adminMvc.perform(post("/api/registry/lines/SITE-RET/LINE-RET/delete-preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blockers").isArray())
                .andExpect(jsonPath("$.blockers[?(@ == 'LOGBOOK_HISTORY_EXISTS')]").isNotEmpty());

        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/registry/lines/SITE-RET/LINE-RET"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGBOOK_HISTORY_EXISTS"));
    }

    private void insertOneReading(MockMvc opMvc, FieldCookies cookies, String submissionId) throws Exception {
        opMvc.perform(post("/api/logbook/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", submissionId)
                        .content(
                                """
                                {"equipmentId":"%s","submissionId":"%s","entries":[{"parameterId":"%s","valueText":"9.1"}]}
                                """
                                        .formatted(equipmentId, submissionId, paramNumericId)))
                .andExpect(status().isCreated());
    }

    private FieldCookies fieldSignIn(long signCount, UvMode uvMode) throws Exception {
        MvcResult challenge = anonymousMvc
                .perform(post("/api/logbook/field/auth/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode challengeBody = objectMapper.readTree(challenge.getResponse().getContentAsString());
        String challengeId = challengeBody.get("challengeId").asText();
        String challengeB64 = challengeBody.get("challenge").asText();
        AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
                operatorCredential, challengeB64, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, signCount, uvMode, false);
        MvcResult verify = anonymousMvc
                .perform(post("/api/logbook/field/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnAssertionTestSupport.verifyRequestJson(challengeId, assertion, null)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode verifyBody = objectMapper.readTree(verify.getResponse().getContentAsString());
        String csrfToken = verifyBody.get("csrfToken").asText();
        Cookie session = findCookie(verify.getResponse().getCookies(), AuthTestSupport.SESSION_COOKIE);
        Cookie stepUp = findCookie(verify.getResponse().getCookies(), "SF_ROUND_STEPUP");
        Cookie xsrf = findCookie(verify.getResponse().getCookies(), "XSRF-TOKEN");
        assertThat(csrfToken).isNotBlank();
        if (xsrf != null) {
            assertThat(csrfToken).isEqualTo(xsrf.getValue());
        }
        return new FieldCookies(session, stepUp, csrfToken);
    }

    private MockMvc fieldMvc(FieldCookies cookies) {
        Cookie xsrf = csrfCookie(cookies);
        return MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .defaultRequest(get("/").cookie(cookies.session(), cookies.stepUp(), xsrf))
                .build();
    }

    private static Cookie csrfCookie(FieldCookies cookies) {
        return new Cookie("XSRF-TOKEN", cookies.csrf());
    }

    private RegistrationPayload enrollOperatorCredential() throws Exception {
        MvcResult tokenResult = adminMvc.perform(
                        post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
                .andExpect(status().isCreated())
                .andReturn();
        String enrollmentToken = objectMapper
                .readTree(tokenResult.getResponse().getContentAsString())
                .get("enrollmentToken")
                .asText();
        MvcResult options = anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String challenge =
                objectMapper.readTree(options.getResponse().getContentAsString()).get("challenge").asText();
        RegistrationPayload payload = WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(enrollmentToken, "phone", payload)))
                .andExpect(status().isCreated());
        return payload;
    }

    private void importCatalog() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-100", "Boiler", "Steam pressure", "bar", "0", "15"},
                new String[] {"EQ-100", "Boiler", "Operator note", "u", null, null}));
        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                "/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        equipmentId = UUID.fromString(body.get(0).get("id").asText());
        qrToken = UUID.fromString(body.get(0).get("qrToken").asText());
        for (JsonNode param : body.get(0).get("parameters")) {
            if ("Steam pressure".equals(param.get("name").asText())) {
                paramNumericId = UUID.fromString(param.get("id").asText());
            } else if ("Operator note".equals(param.get("name").asText())) {
                paramTextId = UUID.fromString(param.get("id").asText());
            }
        }
    }

    private void importCatalogForSiteLine(String siteId, String lineId, String equipmentBusinessId, String parameterName)
            throws Exception {
        String[] catalogRow =
                new String[] {equipmentBusinessId, "Area", parameterName, "u", "0", "1"};
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.<String[]>of(catalogRow));
        adminMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(
                                "/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", siteId)
                        .param("lineId", lineId))
                .andExpect(status().isOk());
    }

    private void ensureSiteLine(String siteCode, String lineCode) {
        if (siteRepository.findById(siteCode).isEmpty()) {
            siteRepository.save(new Site(siteCode, siteCode, "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE));
        }
        if (lineRepository.findById(new LineId(siteCode, lineCode)).isEmpty()) {
            lineRepository.save(new Line(siteCode, lineCode, lineCode, RegistryLifecycle.ACTIVE));
        }
    }

    private static Cookie findCookie(Cookie[] cookies, String name) {
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie;
            }
        }
        return null;
    }

    private record FieldCookies(Cookie session, Cookie stepUp, String csrf) {}
}
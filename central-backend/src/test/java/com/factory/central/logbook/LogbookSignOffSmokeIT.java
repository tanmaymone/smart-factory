package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.registry.Line;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.Site;
import com.factory.central.registry.SiteRepository;
import com.factory.central.registry.SiteStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M58")
class LogbookSignOffSmokeIT {

    private static final String OPERATOR_ID = "operator-m58@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m58";
    private static final String SUPERVISOR_ID = "supervisor-m58@factory.com";
    private static final String SUPERVISOR_PASSWORD = "supervisor-m58";
    private static final String WEBAUTHN_ORIGIN = "https://sf.local";
    private static final String WEBAUTHN_RP_ID = "sf.local";
    private static final String BUCKET = "smart-factory-logbook-m58";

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

    @Container
    static GenericContainer<?> minio = new GenericContainer<>(
                    DockerImageName.parse("alpine/minio:RELEASE.2025-10-15T17-29-55Z")
                            .asCompatibleSubstituteFor("minio/minio"))
            .withEnv("MINIO_ROOT_USER", "minioadmin")
            .withEnv("MINIO_ROOT_PASSWORD", "minioadmin-dev")
            .withCommand("server", "/data")
            .withExposedPorts(9000)
            .withCreateContainerCmdModifier(cmd -> cmd.withUser("0:0"));

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.logbook.public-base-url", () -> WEBAUTHN_ORIGIN);
        registry.add("app.auth.public-base-url", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add(
                "app.logbook.object-storage.endpoint",
                () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("app.logbook.object-storage.bucket", () -> BUCKET);
        registry.add("app.logbook.object-storage.access-key", () -> "minioadmin");
        registry.add("app.logbook.object-storage.secret-key", () -> "minioadmin-dev");
        registry.add("app.logbook.step-up.secret", () -> "01234567890123456789012345678901");
        AuthTestSupport.registerBootstrapAdmin(registry);
        ensureBucket();
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private SiteRepository siteRepository;
    @Autowired private LineRepository lineRepository;

    private MockMvc adminMvc;
    private MockMvc anonymousMvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;
    private RegistrationPayload operatorCredential;
    private UUID equipmentId;
    private UUID paramNumericId;
    private UUID qrToken;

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
                    st.executeUpdate("DELETE FROM logbook_correction_request");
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
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, SUPERVISOR_ID, "Supervisor", ActorRole.SUPERVISOR, SUPERVISOR_PASSWORD);
        adminMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.adminSession(springMvc));
        anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        operatorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, OPERATOR_ID, OPERATOR_PASSWORD));
        supervisorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, SUPERVISOR_ID, SUPERVISOR_PASSWORD));
        ensureSiteLine("INDORE", "LINE-01");
        operatorCredential = enrollOperator();
        importCatalog();
    }

    private void ensureSiteLine(String siteCode, String lineCode) {
        if (siteRepository.findById(siteCode).isEmpty()) {
            siteRepository.save(new Site(siteCode, siteCode, "UTC", SiteStatus.ONLINE, RegistryLifecycle.ACTIVE));
        }
        if (lineRepository.findById(new LineId(siteCode, lineCode)).isEmpty()) {
            lineRepository.save(new Line(siteCode, lineCode, lineCode, RegistryLifecycle.ACTIVE));
        }
    }

    @Test
    void sfM5801FieldRoundIdempotencyAndTimescaleIsolation() throws Exception {
        FieldCookies cookies = fieldSignIn(1L);
        MockMvc opMvc = fieldMvc(cookies);
        String key = "m58-smoke-key";

        byte[] png = LogbookEvidenceTestSupport.smallPng();
        String payload =
                """
                {"equipmentId":"%s","submissionId":"%s","entries":[{"parameterId":"%s","valueText":"12.0","evidenceRef":"%s"}]}
                """
                        .formatted(equipmentId, key, paramNumericId, LogbookEvidenceTestSupport.DEFAULT_REF);
        opMvc.perform(LogbookEvidenceTestSupport.readingsMultipart(
                        LogbookEvidenceTestSupport.payloadPart(payload),
                        LogbookEvidenceTestSupport.evidencePart(LogbookEvidenceTestSupport.DEFAULT_REF, png))
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", key)
                        .cookie(cookies.session(), cookies.stepUp()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.insertedCount").value(1));

        opMvc.perform(LogbookEvidenceTestSupport.readingsMultipart(
                        LogbookEvidenceTestSupport.payloadPart(payload),
                        LogbookEvidenceTestSupport.evidencePart(LogbookEvidenceTestSupport.DEFAULT_REF, png))
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", key)
                        .cookie(cookies.session(), cookies.stepUp()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deduplicatedCount").value(1));

        Long logbookCount = jdbcTemplate.queryForObject("SELECT count(*) FROM logbook_reading", Long.class);
        Long telemetryCount = jdbcTemplate.queryForObject("SELECT count(*) FROM telemetry_history", Long.class);
        assertThat(logbookCount).isEqualTo(1L);
        assertThat(telemetryCount).isZero();
    }

    @Test
    void sfM5802PendingCorrectionLeavesReadingUnchanged() throws Exception {
        FieldCookies cookies = fieldSignIn(1L);
        MockMvc opMvc = fieldMvc(cookies);
        String pendingPayload =
                """
                {"equipmentId":"%s","submissionId":"m58-pending","entries":[{"parameterId":"%s","valueText":"12.0","evidenceRef":"%s"}]}
                """
                        .formatted(equipmentId, paramNumericId, LogbookEvidenceTestSupport.DEFAULT_REF);
        opMvc.perform(LogbookEvidenceTestSupport.readingsMultipart(
                        LogbookEvidenceTestSupport.payloadPart(pendingPayload),
                        LogbookEvidenceTestSupport.evidencePart(
                                LogbookEvidenceTestSupport.DEFAULT_REF, LogbookEvidenceTestSupport.smallPng()))
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "m58-pending")
                        .cookie(cookies.session(), cookies.stepUp()))
                .andExpect(status().isCreated());

        UUID readingId = jdbcTemplate.queryForObject(
                "SELECT id FROM logbook_reading WHERE equipment_id = ? ORDER BY recorded_at DESC LIMIT 1",
                UUID.class,
                equipmentId);

        operatorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"99","reason":"typo fix pending"}
                                """
                                        .formatted(readingId)))
                .andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("12.0");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM logbook_correction_request WHERE reading_id = ?", String.class, readingId))
                .isEqualTo("PENDING");
    }

    @Test
    void sfM5803SupervisorMonitorOkExportForbidden() throws Exception {
        FieldCookies cookies = fieldSignIn(2L);
        String monitorPayload =
                """
                {"equipmentId":"%s","submissionId":"m58-monitor","entries":[{"parameterId":"%s","valueText":"8","evidenceRef":"%s"}]}
                """
                        .formatted(equipmentId, paramNumericId, LogbookEvidenceTestSupport.DEFAULT_REF);
        fieldMvc(cookies)
                .perform(LogbookEvidenceTestSupport.readingsMultipart(
                                LogbookEvidenceTestSupport.payloadPart(monitorPayload),
                                LogbookEvidenceTestSupport.evidencePart(
                                        LogbookEvidenceTestSupport.DEFAULT_REF,
                                        LogbookEvidenceTestSupport.smallPng()))
                        .cookie(csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "m58-monitor")
                        .cookie(cookies.session(), cookies.stepUp()))
                .andExpect(status().isCreated());

        supervisorMvc
                .perform(get("/api/logbook/monitor/overview").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.readingsCount").value(1));

        supervisorMvc
                .perform(get("/api/logbook/admin/readings/export/count")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void sfM5801EnrollmentUrlUsesHttpsSfLocal() throws Exception {
        MvcResult tokenResult = adminMvc.perform(
                        post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
                .andExpect(status().isCreated())
                .andReturn();
        String enrollmentUrl = objectMapper
                .readTree(tokenResult.getResponse().getContentAsString())
                .get("enrollmentUrl")
                .asText();
        assertThat(enrollmentUrl).startsWith("https://sf.local/round/sign-in?enroll=");

        MvcResult byQr = adminMvc.perform(get("/api/logbook/admin/equipment").param("siteId", "INDORE").param("lineId", "LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        String qrUrl = objectMapper.readTree(byQr.getResponse().getContentAsString()).get(0).get("qrUrl").asText();
        assertThat(qrUrl).startsWith("https://sf.local/round/scan/");
    }

    private static void ensureBucket() {
        try (S3Client client =
                S3Client.builder()
                        .endpointOverride(
                                java.net.URI.create(
                                        "http://" + minio.getHost() + ":" + minio.getMappedPort(9000)))
                        .region(Region.US_EAST_1)
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create("minioadmin", "minioadmin-dev")))
                        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                        .build()) {
            client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        } catch (Exception ignored) {
            // idempotent
        }
    }

    private RegistrationPayload enrollOperator() throws Exception {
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
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(
                List.<String[]>of(new String[] {"EQ-M58", "Boiler", "Steam pressure", "bar", "0", "15"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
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
        paramNumericId = UUID.fromString(body.get(0).get("parameters").get(0).get("id").asText());
    }

    private FieldCookies fieldSignIn(long signCount) throws Exception {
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
                operatorCredential, challengeB64, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, signCount, UvMode.REQUIRED, false);
        MvcResult verify = anonymousMvc
                .perform(post("/api/logbook/field/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnAssertionTestSupport.verifyRequestJson(challengeId, assertion, null)))
                .andExpect(status().isOk())
                .andReturn();
        String csrf = objectMapper.readTree(verify.getResponse().getContentAsString()).get("csrfToken").asText();
        Cookie session = findCookie(verify.getResponse().getCookies(), AuthTestSupport.SESSION_COOKIE);
        Cookie stepUp = findCookie(verify.getResponse().getCookies(), "SF_ROUND_STEPUP");
        return new FieldCookies(session, stepUp, csrf);
    }

    private MockMvc fieldMvc(FieldCookies cookies) {
        return MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .defaultRequest(get("/").cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies)))
                .build();
    }

    private static Cookie csrfCookie(FieldCookies cookies) {
        return new Cookie("XSRF-TOKEN", cookies.csrf());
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
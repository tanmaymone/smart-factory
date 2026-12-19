package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient.VisionReadingContext;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient.VisionReadingVerdict;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.ImageIO;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
@Tag("SF-M53-08")
@TestPropertySource(
        properties = {
            "app.logbook.evidence-review.enabled=true",
            "app.logbook.evidence-review.api-key=test-key",
            "app.logbook.evidence-review.model-id=test-model"
        })
class LogbookEvidenceReviewIntegrationTest {

    private static final String OPERATOR_ID = "operator-m53r@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m53r";
    private static final String WEBAUTHN_ORIGIN = "http://localhost:3000";
    private static final String WEBAUTHN_RP_ID = "localhost";
    private static final String BUCKET = "smart-factory-logbook-review-test";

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
        registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.step-up.secret", () -> "01234567890123456789012345678901");
        registry.add(
                "app.logbook.object-storage.endpoint",
                () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("app.logbook.object-storage.bucket", () -> BUCKET);
        registry.add("app.logbook.object-storage.access-key", () -> "minioadmin");
        registry.add("app.logbook.object-storage.secret-key", () -> "minioadmin-dev");
        AuthTestSupport.registerBootstrapAdmin(registry);
        ensureBucket();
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
    @Autowired
    private LogbookEquipmentRepository equipmentRepository;
    @Autowired
    private LineRepository lineRepository;
    @MockitoBean
    private LogbookEvidenceVisionClient visionClient;

    private MockMvc adminMvc;
    private MockMvc anonymousMvc;
    private RegistrationPayload operatorCredential;
    private UUID equipmentId;
    private UUID paramNumericId;
    private final AtomicLong webAuthnSignCount = new AtomicLong(1L);

    @BeforeEach
    void setUp() throws Exception {
        lineRepository
                .findById(new LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    if (line.getLifecycle() != RegistryLifecycle.ACTIVE) {
                        line.apply(line.getName(), RegistryLifecycle.ACTIVE);
                        lineRepository.save(line);
                    }
                });
        jdbcTemplate.execute((java.sql.Connection con) -> {
            boolean priorAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                try (var ps = con.prepareStatement(
                        "SELECT set_config('stationshift.reading_correction', 'on', true)")) {
                    ps.execute();
                }
                try (var st = con.createStatement()) {
                    st.executeUpdate("DELETE FROM logbook_evidence_review");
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
        webAuthnSignCount.set(1L);
    }

    @Test
    void sfM5308Case1NotOkPersistsWithoutChangingValueOrOpeningCorrection() throws Exception {
        when(visionClient.reviewPhoto(anyString(), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<VisionReadingContext> ctxs = invocation.getArgument(1);
            return ctxs.stream()
                    .map(c -> new VisionReadingVerdict(c.readingId(), "NOT_OK", "Gauge photo mismatch"))
                    .toList();
        });
        UUID readingId = submitReading("rev-not-ok", "7.5");
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            String verdict = jdbcTemplate.queryForObject(
                    "SELECT verdict FROM logbook_evidence_review WHERE reading_id = ?", String.class, readingId);
            assertThat(verdict).isEqualTo("NOT_OK");
        });
        assertThat(jdbcTemplate.queryForObject("SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("7.5");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(1) FROM logbook_correction_request WHERE reading_id = ?", Integer.class, readingId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT issues FROM logbook_evidence_review WHERE reading_id = ?", String.class, readingId))
                .contains("mismatch");
    }

    @Test
    void sfM5308Case2OkClearsIssuesOnPersist() throws Exception {
        when(visionClient.reviewPhoto(anyString(), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<VisionReadingContext> ctxs = invocation.getArgument(1);
            return ctxs.stream()
                    .map(c -> new VisionReadingVerdict(c.readingId(), "OK", "ignored noise"))
                    .toList();
        });
        UUID readingId = submitReading("rev-ok", "8.1");
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            String verdict = jdbcTemplate.queryForObject(
                    "SELECT verdict FROM logbook_evidence_review WHERE reading_id = ?", String.class, readingId);
            assertThat(verdict).isEqualTo("OK");
        });
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT issues FROM logbook_evidence_review WHERE reading_id = ?", String.class, readingId))
                .isNull();
    }

    @Test
    void sfM5308Case3ExceptionMarksUnavailableAndIdempotentReplaySkipsSecondVisionCall() throws Exception {
        when(visionClient.reviewPhoto(anyString(), any())).thenThrow(new RuntimeException("vision down"));
        submitReading("rev-fail", "4.0");
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            String verdict = jdbcTemplate.queryForObject(
                    "SELECT verdict FROM logbook_evidence_review LIMIT 1", String.class);
            assertThat(verdict).isEqualTo("UNAVAILABLE");
        });
        verify(visionClient, times(1)).reviewPhoto(anyString(), any());
        FieldCookies cookies = fieldSignIn(UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        String payload =
                """
                {"equipmentId":"%s","submissionId":"rev-fail","entries":[{"parameterId":"%s","valueText":"4.0","evidenceRef":"%s"}]}
                """
                        .formatted(equipmentId, paramNumericId, LogbookEvidenceTestSupport.DEFAULT_REF);
        opMvc.perform(LogbookEvidenceTestSupport.readingsMultipart(
                        LogbookEvidenceTestSupport.payloadPart(payload),
                        LogbookEvidenceTestSupport.evidencePart(LogbookEvidenceTestSupport.DEFAULT_REF, smallPng()))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "rev-fail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insertedCount").value(0));
        await().during(Duration.ofMillis(400)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                verify(visionClient, times(1)).reviewPhoto(anyString(), any()));
    }

    private UUID submitReading(String idempotencyKey, String valueText) throws Exception {
        FieldCookies cookies = fieldSignIn(UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        String payload =
                """
                {"equipmentId":"%s","submissionId":"%s","entries":[{"parameterId":"%s","valueText":"%s","evidenceRef":"%s"}]}
                """
                        .formatted(
                                equipmentId,
                                idempotencyKey,
                                paramNumericId,
                                valueText,
                                LogbookEvidenceTestSupport.DEFAULT_REF);
        MvcResult created = opMvc.perform(LogbookEvidenceTestSupport.readingsMultipart(
                        LogbookEvidenceTestSupport.payloadPart(payload),
                        LogbookEvidenceTestSupport.evidencePart(LogbookEvidenceTestSupport.DEFAULT_REF, smallPng()))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", idempotencyKey))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.readings[0].evidenceReview.verdict").value("PENDING"))
                .andReturn();
        return UUID.fromString(objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("readings")
                .get(0)
                .get("id")
                .asText());
    }

    private static void ensureBucket() {
        String endpoint = "http://" + minio.getHost() + ":" + minio.getMappedPort(9000);
        S3Configuration s3Config = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        try (S3Client client = S3Client.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(java.net.URI.create(endpoint))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("minioadmin", "minioadmin-dev")))
                .serviceConfiguration(s3Config)
                .build()) {
            client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        } catch (Exception ignored) {
            // bucket may already exist
        }
    }

    private static byte[] smallPng() throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.BLUE.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private void importCatalog() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.<String[]>of(
                new String[] {"EQ-M53R", "Boiler", "Steam pressure", "bar", "0", "15"}));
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
        paramNumericId = UUID.fromString(body.get(0).get("parameters").get(0).get("id").asText());
    }

    private RegistrationPayload enrollOperatorCredential() throws Exception {
        MvcResult tokenResult = adminMvc.perform(post(
                        "/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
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
        String challenge = objectMapper
                .readTree(options.getResponse().getContentAsString())
                .get("challenge")
                .asText();
        RegistrationPayload payload = WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(enrollmentToken, "phone", payload)))
                .andExpect(status().isCreated());
        return payload;
    }

    private FieldCookies fieldSignIn(UvMode uvMode) throws Exception {
        long signCount = webAuthnSignCount.getAndIncrement();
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
        return new FieldCookies(session, stepUp, csrfToken);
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
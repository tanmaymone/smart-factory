package com.factory.central.logbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.logbook.storage.S3LogbookObjectStorage;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.Line;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataRetrievalFailureException;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M53")
class LogbookEvidenceIntegrationTest {

    private static final String OPERATOR_ID = "operator-m53@factory.com";
    private static final String VIEWER_ID = "viewer-m53@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m53";
    private static final String VIEWER_PASSWORD = "viewer-m53";
    private static final String WEBAUTHN_ORIGIN = "http://localhost:3000";
    private static final String WEBAUTHN_RP_ID = "localhost";
    private static final String BUCKET = "smart-factory-logbook-test";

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
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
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
    private LogbookParameterRepository parameterRepository;
    @Autowired
    private LineRepository lineRepository;

    @SpyBean
    private S3LogbookObjectStorage objectStorage;

    @SpyBean
    private LogbookReadingJdbcRepository readingJdbcRepository;

    private MockMvc adminMvc;
    private MockMvc anonymousMvc;
    private RegistrationPayload operatorCredential;
    private UUID equipmentId;
    private UUID paramNumericId;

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
                actorRepository, passwordEncoder, VIEWER_ID, "Viewer", ActorRole.VIEWER, VIEWER_PASSWORD);
        adminMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.adminSession(springMvc));
        anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        operatorCredential = enrollOperatorCredential();
        importCatalog();
        purgeBucket();
    }

    @Test
    void sfM5301MultipartUploadStreamingDownloadAndIdempotentRetry() throws Exception {
        FieldCookies cookies = fieldSignIn(1L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        byte[] png = smallPng();
        String payload =
                """
                {"equipmentId":"%s","submissionId":"ev-m53-1","entries":[{"parameterId":"%s","valueText":"7.2"}]}
                """
                        .formatted(equipmentId, paramNumericId);
        MvcResult created = opMvc.perform(multipart("/api/logbook/readings")
                        .file(new MockMultipartFile(
                                "payload", "", MediaType.APPLICATION_JSON_VALUE, payload.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("evidence", "photo.png", "image/png", png))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "ev-m53-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.readings[0].hasEvidence").value(true))
                .andExpect(jsonPath("$.readings[0].evidenceUrl").isNotEmpty())
                .andReturn();
        UUID readingId = UUID.fromString(objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("readings")
                .get(0)
                .get("id")
                .asText());
        anonymousMvc.perform(get("/api/logbook/readings/" + readingId + "/evidence"))
                .andExpect(status().isUnauthorized());
        Cookie viewer = AuthTestSupport.login(springMvc, VIEWER_ID, VIEWER_PASSWORD);
        MockMvc viewerMvc = AuthTestSupport.secureMvc(webApplicationContext, viewer);
        viewerMvc.perform(get("/api/logbook/readings/" + readingId + "/evidence"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("image/jpeg")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("private")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        opMvc.perform(multipart("/api/logbook/readings")
                        .file(new MockMultipartFile(
                                "payload", "", MediaType.APPLICATION_JSON_VALUE, payload.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("evidence", "other.png", "image/png", smallPng()))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "ev-m53-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insertedCount").value(0));
        assertThat(bucketObjectCount()).isEqualTo(1);
    }

    @Test
    void sfM5303RejectsSpoofedMultipartEvidence() throws Exception {
        FieldCookies cookies = fieldSignIn(2L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        String payload =
                """
                {"equipmentId":"%s","submissionId":"ev-spoof","entries":[{"parameterId":"%s","valueText":"1"}]}
                """
                        .formatted(equipmentId, paramNumericId);
        MockMultipartFile fake = new MockMultipartFile(
                "evidence", "photo.jpg", "image/jpeg", "not-an-image".getBytes(StandardCharsets.UTF_8));
        opMvc.perform(multipart("/api/logbook/readings")
                        .file(new MockMultipartFile(
                                "payload", "", MediaType.APPLICATION_JSON_VALUE, payload.getBytes(StandardCharsets.UTF_8)))
                        .file(fake)
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "ev-spoof"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("EVIDENCE_UNSUPPORTED_MEDIA_TYPE"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(1) FROM logbook_reading", Integer.class))
                .isZero();
    }

    @Test
    void sfM5304InactiveLineRejectsBeforeObjectPut() throws Exception {
        lineRepository
                .findById(new LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.DRAFT);
                    lineRepository.save(line);
                });
        FieldCookies cookies = fieldSignIn(3L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        String payload =
                """
                {"equipmentId":"%s","submissionId":"ev-inactive","entries":[{"parameterId":"%s","valueText":"1"}]}
                """
                        .formatted(equipmentId, paramNumericId);
        opMvc.perform(multipart("/api/logbook/readings")
                        .file(new MockMultipartFile(
                                "payload", "", MediaType.APPLICATION_JSON_VALUE, payload.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("evidence", "photo.png", "image/png", smallPng()))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "ev-inactive"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LINE_NOT_ACTIVE"));
    }

    @Test
    void sfM5301OrphanRollbackOnDbFailure() throws Exception {
        AtomicBoolean failInsert = new AtomicBoolean(true);
        org.mockito.Mockito.doAnswer(invocation -> {
                    if (failInsert.getAndSet(false)) {
                        throw new DataRetrievalFailureException("simulated insert failure");
                    }
                    return invocation.callRealMethod();
                })
                .when(readingJdbcRepository)
                .insertReading(
                        any(),
                        anyString(),
                        anyString(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyString(),
                        any(),
                        anyString(),
                        any(),
                        any(),
                        any(),
                        anyString());

        FieldCookies cookies = fieldSignIn(4L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        String payload =
                """
                {"equipmentId":"%s","submissionId":"ev-orphan","entries":[{"parameterId":"%s","valueText":"3"}]}
                """
                        .formatted(equipmentId, paramNumericId);
        try {
            opMvc.perform(multipart("/api/logbook/readings")
                            .file(new MockMultipartFile(
                                    "payload",
                                    "",
                                    MediaType.APPLICATION_JSON_VALUE,
                                    payload.getBytes(StandardCharsets.UTF_8)))
                            .file(new MockMultipartFile("evidence", "photo.png", "image/png", smallPng()))
                            .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                            .header("X-XSRF-TOKEN", cookies.csrf())
                            .header("Idempotency-Key", "ev-orphan"));
        } catch (Exception ex) {
            assertThat(ex).hasRootCauseInstanceOf(DataRetrievalFailureException.class);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(1) FROM logbook_reading", Integer.class))
                .isZero();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(bucketObjectCount()).isZero();
        org.mockito.Mockito.reset(readingJdbcRepository);
    }

    @Test
    void sfM5304OversizeEvidenceMultipartReturns413EvidenceCode() throws Exception {
        FieldCookies cookies = fieldSignIn(5L, UvMode.REQUIRED);
        MockMvc opMvc = fieldMvc(cookies);
        byte[] oversize = new byte[11 * 1024 * 1024];
        oversize[0] = (byte) 0xFF;
        oversize[1] = (byte) 0xD8;
        oversize[2] = (byte) 0xFF;
        String payload =
                """
                {"equipmentId":"%s","submissionId":"ev-huge","entries":[{"parameterId":"%s","valueText":"1"}]}
                """
                        .formatted(equipmentId, paramNumericId);
        opMvc.perform(multipart("/api/logbook/readings")
                        .file(new MockMultipartFile(
                                "payload", "", MediaType.APPLICATION_JSON_VALUE, payload.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("evidence", "big.jpg", "image/jpeg", oversize))
                        .cookie(cookies.session(), cookies.stepUp(), csrfCookie(cookies))
                        .header("X-XSRF-TOKEN", cookies.csrf())
                        .header("Idempotency-Key", "ev-huge"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("EVIDENCE_FILE_TOO_LARGE"));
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

    private static S3Client testS3Client() {
        String endpoint = "http://" + minio.getHost() + ":" + minio.getMappedPort(9000);
        S3Configuration s3Config = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        return S3Client.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(java.net.URI.create(endpoint))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("minioadmin", "minioadmin-dev")))
                .serviceConfiguration(s3Config)
                .build();
    }

    private static int bucketObjectCount() {
        try (S3Client client = testS3Client()) {
            return client.listObjectsV2(ListObjectsV2Request.builder().bucket(BUCKET).build())
                    .contents()
                    .size();
        }
    }

    private static void purgeBucket() {
        try (S3Client client = testS3Client()) {
            var listing = client.listObjectsV2(ListObjectsV2Request.builder().bucket(BUCKET).build());
            if (listing.contents().isEmpty()) {
                return;
            }
            List<ObjectIdentifier> keys = listing.contents().stream()
                    .map(o -> ObjectIdentifier.builder().key(o.key()).build())
                    .toList();
            client.deleteObjects(DeleteObjectsRequest.builder()
                    .bucket(BUCKET)
                    .delete(Delete.builder().objects(keys).build())
                    .build());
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
                new String[] {"EQ-M53", "Boiler", "Steam pressure", "bar", "0", "15"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        MvcResult list = adminMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                "/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        equipmentId = UUID.fromString(body.get(0).get("id").asText());
        paramNumericId =
                UUID.fromString(body.get(0).get("parameters").get(0).get("id").asText());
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
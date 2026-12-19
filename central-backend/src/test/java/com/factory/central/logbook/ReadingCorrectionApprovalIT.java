package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import javax.imageio.ImageIO;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessException;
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
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M56")
class ReadingCorrectionApprovalIT {

    private static final String OPERATOR_ID = "operator-m56@factory.com";
    private static final String OPERATOR_B_ID = "operator-b-m56@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m56";
    private static final String SUPERVISOR_ID = "supervisor-m56@factory.com";
    private static final String SUPERVISOR_PASSWORD = "supervisor-m56";
    private static final String BUCKET = "smart-factory-logbook-m56";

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
        registry.add(
                "app.logbook.object-storage.endpoint",
                () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("app.logbook.object-storage.bucket", () -> BUCKET);
        registry.add("app.logbook.object-storage.access-key", () -> "minioadmin");
        registry.add("app.logbook.object-storage.secret-key", () -> "minioadmin-dev");
        AuthTestSupport.registerBootstrapAdmin(registry);
        ensureBucket();
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    private MockMvc adminMvc;
    private MockMvc operatorMvc;
    private MockMvc supervisorMvc;
    private MockMvc viewerMvc;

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
                    st.executeUpdate("DELETE FROM logbook_correction_request");
                    st.executeUpdate("DELETE FROM logbook_operator_supervisor");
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

        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, OPERATOR_ID, "Operator", ActorRole.OPERATOR, OPERATOR_PASSWORD);
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, OPERATOR_B_ID, "Operator B", ActorRole.OPERATOR, OPERATOR_PASSWORD);
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                SUPERVISOR_ID,
                "Supervisor",
                ActorRole.SUPERVISOR,
                SUPERVISOR_PASSWORD);
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, "viewer-m56@factory.com", "Viewer", ActorRole.VIEWER, "viewer-m56");

        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(springMvc));
        operatorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, OPERATOR_ID, OPERATOR_PASSWORD));
        supervisorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, SUPERVISOR_ID, SUPERVISOR_PASSWORD));
        viewerMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, "viewer-m56@factory.com", "viewer-m56"));
        seedCatalog();
    }

    @Test
    void sfM5601ApproveUpdateAndDelete() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingA = UuidCreator.getTimeOrderedEpoch();
        UUID readingB = UuidCreator.getTimeOrderedEpoch();
        Instant now = Instant.now();
        insertReading(readingA, equipId, paramId, "42.5", 42.5d, now);
        insertReading(readingB, equipId, paramId, "99.0", 99.0d, now.minusSeconds(60));

        String reqA = createCorrection(readingA, "UPDATE", "43.0", "Gauge parallax");
        String reqB = createCorrection(readingB, "DELETE", null, "Duplicate entry");

        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqA + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\":\"Verified\"}"))
                .andExpect(status().isOk());
        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqB + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingA))
                .isEqualTo("43.0");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM logbook_reading WHERE id = ?", Integer.class, readingB))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM logbook_reading_correction WHERE request_id = ?::uuid",
                        Integer.class,
                        reqA))
                .isEqualTo(1);
    }

    @Test
    void sfM5601bApprovedUpdateOnReadingWithEvidenceObjectKey() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        String objectKey = "evidence/m56-update-" + readingId + ".jpg";
        uploadEvidenceObject(objectKey, smallJpeg());
        insertReading(
                readingId,
                "INDORE",
                "LINE-01",
                equipId,
                paramId,
                "50.0",
                50.0d,
                OPERATOR_ID,
                Instant.now(),
                objectKey);

        String reqId = createCorrection(readingId, "UPDATE", "51.0", "Gauge misread");
        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("51.0");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT evidence_object_key FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo(objectKey);
    }

    @Test
    @Tag("SF-M59-02")
    void sfM5902AdhocCorrectionSnapshotAndImmutability() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        insertAdhocReading(readingId, equipId, "Field note", "psi", "100", Instant.now());
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "UPDATE logbook_reading SET value_text = 'hacked' WHERE id = ?", readingId))
                .isInstanceOf(DataAccessException.class);
        String reqId = createCorrection(readingId, "UPDATE", "101", "Transcription fix");
        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\":\"ok\"}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("101");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT adhoc_name FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("Field note");
        assertThat(jdbcTemplate.queryForObject(
                        """
                        SELECT adhoc_name FROM logbook_reading_correction
                         WHERE reading_id = ?
                        """,
                        String.class,
                        readingId))
                .isEqualTo("Field note");
    }

    @Test
    void sfM5602DuplicatePendingAndBlankReason() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        insertReading(readingId, equipId, paramId, "10", 10d, Instant.now());

        createCorrection(readingId, "UPDATE", "11", "first");
        operatorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"12","reason":"second"}
                                """
                                        .formatted(readingId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CORRECTION_ALREADY_PENDING"));

        operatorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"11","reason":"   "}
                                """
                                        .formatted(readingId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CORRECTION_REASON_REQUIRED"));
    }

    @Test
    void sfM5603SelfApprovalForbidden() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        insertReading(readingId, equipId, paramId, "5", 5d, Instant.now());
        String reqId = createCorrection(readingId, "UPDATE", "6", "self check");

        actorRepository.findById(OPERATOR_ID).ifPresent(actor -> {
            actor.setRole(ActorRole.ONBOARDING_ADMIN);
            actorRepository.save(actor);
        });
        MockMvc promotedAdminMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, OPERATOR_ID, OPERATOR_PASSWORD));

        promotedAdminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CORRECTION_SELF_APPROVAL_FORBIDDEN"));
    }

    @Test
    void sfM5604RejectImmutableReadingAndConcurrentCas() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        insertReading(readingId, equipId, paramId, "42.5", 42.5d, Instant.now());
        String reqId = createCorrection(readingId, "UPDATE", "43", "adjust");

        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewNote\":\"Photo matches\"}"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT value_text FROM logbook_reading WHERE id = ?", String.class, readingId))
                .isEqualTo("42.5");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM logbook_reading_correction WHERE request_id = ?::uuid",
                        Integer.class,
                        reqId))
                .isZero();

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        UUID reading2 = UuidCreator.getTimeOrderedEpoch();
        insertReading(reading2, equipId, paramId, "1", 1d, Instant.now());
        String req2 = createCorrection(reading2, "DELETE", null, "remove");

        Runnable review = () -> {
            try {
                start.await();
                MvcResult result = adminMvc.perform(post("/api/logbook/admin/correction-requests/" + req2 + "/approve")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                        .andReturn();
                if (result.getResponse().getStatus() == 200) {
                    ok.incrementAndGet();
                } else if (result.getResponse().getStatus() == 409) {
                    conflict.incrementAndGet();
                }
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        };
        Thread t1 = new Thread(review);
        Thread t2 = new Thread(review);
        t1.start();
        t2.start();
        start.countDown();
        t1.join();
        t2.join();
        assertThat(ok.get() + conflict.get()).isEqualTo(2);
        assertThat(ok.get()).isEqualTo(1);
        assertThat(conflict.get()).isEqualTo(1);

        MvcResult audit = adminMvc.perform(get("/api/logbook/admin/audit")
                        .param("kind", "correction_rejected")
                        .param("page", "0")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andReturn();
        long rejectedEvents = objectMapper
                .readTree(audit.getResponse().getContentAsString())
                .get("totalElements")
                .asLong();
        assertThat(rejectedEvents).isGreaterThanOrEqualTo(1);
    }

    @Test
    void sfM5605SupervisorScopeAndNonAdminApprovalDenials() throws Exception {
        UUID indoreEq = equipmentId("CORR-EQ");
        UUID puneEq = equipmentIdOnSite("PUNE", "LINE-01", "PUNE-EQ");
        UUID indoreParam = parameterId(indoreEq, "P1");
        UUID puneParam = parameterId(puneEq, "P1");

        adminMvc.perform(post("/api/logbook/admin/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"operatorActorId":"%s","supervisorActorId":"%s","siteId":"INDORE"}
                                """
                                        .formatted(OPERATOR_ID, SUPERVISOR_ID)))
                .andExpect(status().isCreated());

        UUID readingIndoreOpA = UuidCreator.getTimeOrderedEpoch();
        UUID readingPuneOpA = UuidCreator.getTimeOrderedEpoch();
        UUID readingIndoreOpB = UuidCreator.getTimeOrderedEpoch();
        Instant now = Instant.now();
        insertReading(readingIndoreOpA, "INDORE", "LINE-01", indoreEq, indoreParam, "1", 1d, OPERATOR_ID, now);
        insertReading(readingPuneOpA, "PUNE", "LINE-01", puneEq, puneParam, "2", 2d, OPERATOR_ID, now);
        insertReading(readingIndoreOpB, "INDORE", "LINE-01", indoreEq, indoreParam, "3", 3d, OPERATOR_B_ID, now);

        supervisorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"1.1","reason":"assigned op"}
                                """
                                        .formatted(readingIndoreOpA)))
                .andExpect(status().isCreated());

        supervisorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"2.1","reason":"wrong site"}
                                """
                                        .formatted(readingPuneOpA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CORRECTION_SCOPE_FORBIDDEN"));

        supervisorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"readingId":"%s","action":"UPDATE","proposedValueText":"3.1","reason":"unassigned op"}
                                """
                                        .formatted(readingIndoreOpB)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CORRECTION_SCOPE_FORBIDDEN"));

        UUID readingAdminGate = UuidCreator.getTimeOrderedEpoch();
        insertReading(
                readingAdminGate, "INDORE", "LINE-01", indoreEq, indoreParam, "8", 8d, OPERATOR_ID, now.plusSeconds(1));
        String pending = createCorrection(readingAdminGate, "UPDATE", "9", "admin gate");
        operatorMvc.perform(post("/api/logbook/admin/correction-requests/" + pending + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        viewerMvc.perform(get("/api/logbook/admin/correction-requests").param("status", "PENDING"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void sfM5606MinioEvidenceRetentionAfterDeleteApproval() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        String objectKey = "evidence/m56-" + readingId + ".jpg";
        byte[] jpeg = smallJpeg();
        uploadEvidenceObject(objectKey, jpeg);
        insertReading(
                readingId,
                "INDORE",
                "LINE-01",
                equipId,
                paramId,
                "99.0",
                99.0d,
                OPERATOR_ID,
                Instant.now(),
                objectKey);

        String reqId = createCorrection(readingId, "DELETE", null, "Duplicate with photo");
        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM logbook_reading WHERE id = ?", Integer.class, readingId))
                .isZero();
        try (S3Client client = testS3Client()) {
            client.headObject(HeadObjectRequest.builder().bucket(BUCKET).key(objectKey).build());
        }

        adminMvc.perform(get("/api/logbook/readings/" + readingId + "/evidence"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("image/jpeg")));
        operatorMvc.perform(get("/api/logbook/readings/" + readingId + "/evidence"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("READING_NOT_FOUND"));
    }

    @Test
    void sfM5607HikariGucClearedAfterApproveCommitAndRollback() throws Exception {
        UUID equipId = equipmentId("CORR-EQ");
        UUID paramId = parameterId(equipId, "P1");
        UUID readingId = UuidCreator.getTimeOrderedEpoch();
        insertReading(readingId, "INDORE", "LINE-01", equipId, paramId, "7", 7d, OPERATOR_ID, Instant.now());
        String reqId = createCorrection(readingId, "UPDATE", "8", "guc hygiene");

        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + reqId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        assertGucClearedOnNextCheckout();

        UUID readingRollback = UuidCreator.getTimeOrderedEpoch();
        insertReading(
                readingRollback, "INDORE", "LINE-01", equipId, paramId, "9", 9d, OPERATOR_ID, Instant.now());
        String rollbackReq = createCorrection(readingRollback, "DELETE", null, "rollback path");
        jdbcTemplate.execute((java.sql.Connection con) -> {
            boolean priorAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try {
                try (var ps = con.prepareStatement(
                        "SELECT set_config('stationshift.reading_correction', 'on', true)")) {
                    ps.execute();
                }
                try (var ps = con.prepareStatement("DELETE FROM logbook_reading WHERE id = ?")) {
                    ps.setObject(1, readingRollback);
                    ps.executeUpdate();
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

        adminMvc.perform(post("/api/logbook/admin/correction-requests/" + rollbackReq + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
        assertGucClearedOnNextCheckout();
    }

    private String createCorrection(UUID readingId, String action, String proposed, String reason) throws Exception {
        String body =
                """
                {"readingId":"%s","action":"%s","proposedValueText":%s,"reason":"%s"}
                """
                        .formatted(
                                readingId,
                                action,
                                proposed == null ? "null" : "\"" + proposed + "\"",
                                reason);
        MvcResult result = operatorMvc.perform(post("/api/logbook/correction-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private void seedCatalog() throws Exception {
        MockMultipartFile sheet = CatalogXlsxTestSupport.multipart(
                Collections.singletonList(new String[] {"CORR-EQ", "Area", "P1", "u", "0", "100"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(sheet)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
        MockMultipartFile pune = CatalogXlsxTestSupport.multipart(
                Collections.singletonList(new String[] {"PUNE-EQ", "Area", "P1", "u", "0", "100"}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(pune)
                        .param("siteId", "PUNE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private UUID equipmentId(String businessId) throws Exception {
        return equipmentIdOnSite("INDORE", "LINE-01", businessId);
    }

    private UUID equipmentIdOnSite(String siteId, String lineId, String businessId) throws Exception {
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
        throw new IllegalStateException("equipment missing");
    }

    private UUID parameterId(UUID equipmentId, String name) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM logbook_parameter WHERE equipment_id = ? AND name = ?", UUID.class, equipmentId, name);
    }

    private void insertAdhocReading(
            UUID id, UUID equipmentId, String adhocName, String adhocUnit, String valueText, Instant recordedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, adhoc_name, adhoc_unit,
                    value_text, recorded_by, recorded_at, idempotency_key)
                VALUES (?, 'INDORE', 'LINE-01', ?, NULL, ?, ?, ?, ?, ?, ?)
                """,
                id,
                equipmentId,
                adhocName,
                adhocUnit,
                valueText,
                OPERATOR_ID,
                Timestamp.from(recordedAt),
                "adhoc-" + id);
    }

    private void insertReading(
            UUID id, UUID equipmentId, UUID parameterId, String valueText, Double valueNumeric, Instant recordedAt) {
        insertReading(
                id, "INDORE", "LINE-01", equipmentId, parameterId, valueText, valueNumeric, OPERATOR_ID, recordedAt);
    }

    private void insertReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt) {
        insertReading(id, siteId, lineId, equipmentId, parameterId, valueText, valueNumeric, recordedBy, recordedAt, null);
    }

    private void insertReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            String evidenceObjectKey) {
        jdbcTemplate.update(
                """
                INSERT INTO logbook_reading (
                    id, site_id, line_id, equipment_id, parameter_id, value_text, value_numeric,
                    recorded_by, recorded_at, idempotency_key, evidence_object_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                siteId,
                lineId,
                equipmentId,
                parameterId,
                valueText,
                valueNumeric,
                recordedBy,
                Timestamp.from(recordedAt),
                id.toString(),
                evidenceObjectKey);
    }

    private static void ensureBucket() {
        try (S3Client client = testS3Client()) {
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

    private static void uploadEvidenceObject(String key, byte[] body) {
        try (S3Client client = testS3Client()) {
            client.putObject(
                    PutObjectRequest.builder().bucket(BUCKET).key(key).contentType("image/jpeg").build(),
                    RequestBody.fromBytes(body));
        }
    }

    private static byte[] smallJpeg() throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.RED.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private void assertGucClearedOnNextCheckout() throws Exception {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        config.setUsername(postgres.getUsername());
        config.setPassword(postgres.getPassword());
        config.setMaximumPoolSize(1);
        try (HikariDataSource ds = new HikariDataSource(config)) {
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
}
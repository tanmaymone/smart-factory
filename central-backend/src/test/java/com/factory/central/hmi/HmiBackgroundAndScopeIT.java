package com.factory.central.hmi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.storage.AssertingHmiObjectStorage;
import com.factory.central.hmi.storage.HmiObjectStorage;
import com.factory.central.hmi.storage.S3HmiObjectStorage;
import com.factory.central.registry.Line;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryDeletePreviewResponse;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryScopeDeleteService;
import com.factory.central.registry.Site;
import com.factory.central.registry.SiteRepository;
import com.factory.central.registry.SiteStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(HmiBackgroundAndScopeIT.StorageTestConfig.class)
@Tag("SF-M71")
class HmiBackgroundAndScopeIT extends HmiM71TestSupport {

    private static final String BUCKET = "smart-factory-hmi-test";
    private static final String VIEWER_ID = "viewer-m71@factory.com";
    private static final String VIEWER_PASSWORD = "viewer-m71";

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @Container
    static final GenericContainer<?> minio = new GenericContainer<>(
                    DockerImageName.parse("alpine/minio:RELEASE.2025-10-15T17-29-55Z")
                            .asCompatibleSubstituteFor("minio/minio"))
            .withEnv("MINIO_ROOT_USER", "minioadmin")
            .withEnv("MINIO_ROOT_PASSWORD", "minioadmin-dev")
            .withCommand("server", "/data")
            .withExposedPorts(9000)
            .withCreateContainerCmdModifier(cmd -> cmd.withUser("0:0"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add(
                "app.hmi.object-storage.endpoint",
                () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("app.hmi.object-storage.bucket", () -> BUCKET);
        registry.add("app.hmi.object-storage.access-key", () -> "minioadmin");
        registry.add("app.hmi.object-storage.secret-key", () -> "minioadmin-dev");
        ensureBucket();
    }

    @TestConfiguration
    static class StorageTestConfig {
        @Bean
        @Primary
        HmiObjectStorage assertingHmiObjectStorage(HmiProperties hmiProperties) {
            return new AssertingHmiObjectStorage(new S3HmiObjectStorage(hmiProperties));
        }
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private SiteRepository siteRepository;
    @Autowired private RegistryScopeDeleteService scopeDeleteService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeHmiData(jdbc);
        purgeBucket();
        activateLine(lineRepository, "INDORE", "LINE-01");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, VIEWER_ID, "Viewer", ActorRole.VIEWER, VIEWER_PASSWORD);
        Cookie viewerCookie = AuthTestSupport.login(springMvc, VIEWER_ID, VIEWER_PASSWORD);
        viewerMvc = mvc(ctx, viewerCookie);
    }

    @Test
    @Tag("SF-M71-04")
    void backgroundUploadScopeDeleteAndMediaGates() throws Exception {
        String screenId = createScreen("BG", "INDORE", "LINE-01");
        String versionId = createStaticDraft(screenId);

        viewerMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(pngFile("tiny.png", smallPng())))
                .andExpect(status().isForbidden());

        byte[] maxPng = paddedPng(10_485_760);
        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(pngFile("bg.png", maxPng)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value(2));

        byte[] downloaded = adminMvc.perform(
                        get("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(downloaded).isEqualTo(maxPng);

        viewerMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .param("expectedRevision", "2"))
                .andExpect(status().isForbidden());

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .param("expectedRevision", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(3));

        adminMvc.perform(get("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HMI_BACKGROUND_NOT_FOUND"));

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .param("expectedRevision", "3"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HMI_BACKGROUND_NOT_FOUND"));

        assertThat(bucketObjectCount()).isZero();

        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(jpegFile("photo.jpg", smallJpeg())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value(4));

        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(jpegFile("photo.jpg", smallJpeg()))
                        .param("expectedRevision", "1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_CONFLICT"));

        int objectsAfterConflict = bucketObjectCount();
        assertThat(objectsAfterConflict).isEqualTo(1);

        byte[] oversize = paddedPng(10_485_761);
        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(pngFile("big.png", oversize)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("HMI_BACKGROUND_TOO_LARGE"));

        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(new MockMultipartFile(
                                "file", "evil.svg", "image/png", "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes())))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("HMI_BACKGROUND_UNSUPPORTED_MEDIA"));

        byte[] jpeg = smallJpeg();
        adminMvc.perform(multipart("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/background")
                        .file(new MockMultipartFile("file", "fake.png", "image/png", jpeg)))
                .andExpect(status().isUnsupportedMediaType());

        Site draftSite = new Site("HMI-DEL", "Hmi Del", "UTC", SiteStatus.ONLINE, RegistryLifecycle.DRAFT, null, null);
        siteRepository.save(draftSite);
        lineRepository.save(new Line("HMI-DEL", "L1", "L1", RegistryLifecycle.DRAFT));
        String delScreenId = createScreen("D", "HMI-DEL", "L1");
        String delVersionId = createStaticDraft(delScreenId);
        adminMvc.perform(multipart("/api/hmi/screens/" + delScreenId + "/versions/" + delVersionId + "/background")
                        .file(pngFile("del.png", smallPng())))
                .andExpect(status().isCreated());
        assertThat(bucketObjectCount()).isGreaterThan(0);

        RegistryDeletePreviewResponse preview = scopeDeleteService.previewLine("HMI-DEL", "L1", false);
        assertThat(preview.hmiScreenCount()).isGreaterThan(0);
        assertThat(preview.blockers()).doesNotContain("HMI");

        int beforeDelete = bucketObjectCount();
        scopeDeleteService.deleteLine(
                new ActorContext(AuthTestSupport.ADMIN_ID, "Admin", ActorRole.ONBOARDING_ADMIN), "HMI-DEL", "L1");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM hmi_screen WHERE site_id = 'HMI-DEL'", Integer.class))
                .isZero();
        assertThat(bucketObjectCount()).isLessThan(beforeDelete);
    }

    private String createScreen(String code, String siteId, String lineId) throws Exception {
        return objectMapper
                .readTree(adminMvc.perform(post("/api/hmi/screens")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"siteId":"%s","lineId":"%s","screenCode":"%s","name":"%s","isDefault":false}
                                        """
                                        .formatted(siteId, lineId, code, code)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("id")
                .asText();
    }

    private String createStaticDraft(String screenId) throws Exception {
        return objectMapper
                .readTree(adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"canvasWidth":800,"canvasHeight":600,"elements":[
                                          {"type":"STATIC_TEXT_BOX","id":"t","x":0,"y":0,"width":80,"height":20,"z":0,
                                           "click":{"type":"NONE"},"rules":[],"text":"Hi"}]}
                                        """))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("id")
                .asText();
    }

    private static MockMultipartFile pngFile(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "image/png", bytes);
    }

    private static MockMultipartFile jpegFile(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "image/jpeg", bytes);
    }

    private static byte[] smallPng() throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.BLUE.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static byte[] smallJpeg() throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.RED.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private static byte[] paddedPng(int size) throws Exception {
        byte[] base = smallPng();
        byte[] out = Arrays.copyOf(base, size);
        out[0] = (byte) 0x89;
        out[1] = 0x50;
        out[2] = 0x4E;
        out[3] = 0x47;
        return out;
    }

    private static void ensureBucket() {
        try (S3Client client = testS3Client()) {
            client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        } catch (Exception ignored) {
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
}
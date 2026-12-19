package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import com.factory.central.access.AuthTestSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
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

/**
 * Ensures review can be toggled on at boot without DeepInfra credentials; inserts still mark UNAVAILABLE
 * when {@code isConfigured()} is false.
 */
@SpringBootTest
@Testcontainers
@Tag("OPS")
@TestPropertySource(
        properties = {
            "app.logbook.evidence-review.enabled=true",
            "app.logbook.evidence-review.api-key=",
            "app.logbook.evidence-review.model-id="
        })
class LogbookEvidenceReviewBlankKeyStartupIT {

    private static final String BUCKET = "smart-factory-logbook-blank-review";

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

    @Test
    void contextLoadsWithEvidenceReviewEnabledAndBlankApiKey() {}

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
}
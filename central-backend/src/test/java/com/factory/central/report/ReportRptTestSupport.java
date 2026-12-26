package com.factory.central.report;

import com.factory.central.recipe.RecipeM61TestSupport;
import com.factory.central.registry.RegistryLifecycle;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;

public abstract class ReportRptTestSupport extends RecipeM61TestSupport {

    public static byte[] validTinyPng() {
        try {
            BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static void setTagLifecycle(JdbcTemplate jdbc, String siteId, String lineId, String tagCode, RegistryLifecycle lifecycle) {
        jdbc.update(
                "UPDATE tag_mappings SET lifecycle = ? WHERE site_id = ? AND line_id = ? AND tag_code = ?",
                lifecycle.name(),
                siteId,
                lineId,
                tagCode);
    }

    public static void insertTelemetry(
            JdbcTemplate jdbc,
            String siteId,
            String lineId,
            String tagCode,
            Instant time,
            double numericValue,
            String quality) {
        jdbc.update(
                """
                INSERT INTO telemetry_history (time, site_id, line_id, tag_code, numeric_value, quality)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                OffsetDateTime.ofInstant(time, ZoneOffset.UTC),
                siteId,
                lineId,
                tagCode,
                numericValue,
                quality);
    }

    public static long telemetryCount(JdbcTemplate jdbc) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM telemetry_history", Long.class);
        return count == null ? 0 : count;
    }

    @SuppressWarnings("resource")
    public static GenericContainer<?> minio() {
        return new GenericContainer<>(
                        DockerImageName.parse("alpine/minio:RELEASE.2025-10-15T17-29-55Z")
                                .asCompatibleSubstituteFor("minio/minio"))
                .withEnv("MINIO_ROOT_USER", "minioadmin")
                .withEnv("MINIO_ROOT_PASSWORD", "minioadmin-dev")
                .withCommand("server", "/data")
                .withExposedPorts(9000)
                .withCreateContainerCmdModifier(cmd -> cmd.withUser("0:0"));
    }

    public static void ensureReportMinioBucket(GenericContainer<?> minio) {
        try (S3Client client = reportTestS3Client(minio)) {
            client.createBucket(CreateBucketRequest.builder().bucket("report-test").build());
        } catch (Exception ignored) {
            // bucket may already exist
        }
    }

    private static S3Client reportTestS3Client(GenericContainer<?> minio) {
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

    public static void registerReportProperties(DynamicPropertyRegistry registry, GenericContainer<?> minio) {
        registerBaseProperties(registry);
        registry.add(
                "app.report.object-storage.endpoint",
                () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("app.report.object-storage.bucket", () -> "report-test");
        registry.add("app.report.object-storage.access-key", () -> "minioadmin");
        registry.add("app.report.object-storage.secret-key", () -> "minioadmin-dev");
        ensureReportMinioBucket(minio);
    }

    public static void purgeReportData(JdbcTemplate jdbc) {
        jdbc.execute("ALTER TABLE report_format_version DISABLE TRIGGER trg_report_format_version_published_immutable");
        try {
            jdbc.update("DELETE FROM report_format_version");
            jdbc.update("DELETE FROM report_format");
            jdbc.update("DELETE FROM site_branding");
        } finally {
            jdbc.execute("ALTER TABLE report_format_version ENABLE TRIGGER trg_report_format_version_published_immutable");
        }
    }

}
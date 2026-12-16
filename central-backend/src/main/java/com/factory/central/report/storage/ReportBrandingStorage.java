package com.factory.central.report.storage;

import com.factory.central.report.ReportProperties;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
public class ReportBrandingStorage {

    private final ReportProperties.ObjectStorage properties;
    private final S3Client client;

    public ReportBrandingStorage(ReportProperties properties) {
        this.properties = properties.getObjectStorage();
        if (this.properties.getEndpoint().isBlank() || this.properties.getBucket().isBlank()) {
            this.client = null;
            return;
        }
        UrlConnectionHttpClient.Builder http = UrlConnectionHttpClient.builder()
                .connectionTimeout(java.time.Duration.ofMillis(this.properties.getConnectTimeoutMs()))
                .socketTimeout(java.time.Duration.ofMillis(this.properties.getSocketTimeoutMs()));
        S3Configuration s3Config =
                S3Configuration.builder().pathStyleAccessEnabled(this.properties.isPathStyle()).build();
        this.client = S3Client.builder()
                .region(Region.of(this.properties.getRegion()))
                .endpointOverride(URI.create(this.properties.getEndpoint()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                        this.properties.getAccessKey(), this.properties.getSecretKey())))
                .serviceConfiguration(s3Config)
                .httpClient(http.build())
                .overrideConfiguration(c ->
                        c.apiCallTimeout(java.time.Duration.ofMillis(this.properties.getCallTimeoutMs())))
                .build();
    }

    public static String brandingKey(String siteId, UUID fileId, String ext) {
        String safeSite = siteId.replace('/', '_').replace('\\', '_');
        return "branding/" + safeSite + "/" + fileId + "." + ext;
    }

    public void putObject(String key, byte[] content, String contentType) {
        requireClient();
        try {
            client.putObject(
                    PutObjectRequest.builder()
                            .bucket(properties.getBucket())
                            .key(key)
                            .contentType(contentType)
                            .build(),
                    software.amazon.awssdk.core.sync.RequestBody.fromBytes(content));
        } catch (RuntimeException ex) {
            throw new ReportException(
                    ReportErrorCode.STORAGE_UNAVAILABLE, "Object storage unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public Optional<byte[]> getObject(String key) {
        requireClient();
        try {
            var bytes = client.getObject(
                    GetObjectRequest.builder().bucket(properties.getBucket()).key(key).build(),
                    ResponseTransformer.toBytes());
            return Optional.of(bytes.asByteArray());
        } catch (NoSuchKeyException ex) {
            return Optional.empty();
        } catch (RuntimeException ex) {
            throw new ReportException(
                    ReportErrorCode.STORAGE_UNAVAILABLE, "Object storage unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public void deleteQuietly(String key) {
        if (client == null || key == null || key.isBlank()) {
            return;
        }
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(key)
                    .build());
        } catch (RuntimeException ignored) {
            // best effort
        }
    }

    @PreDestroy
    public void close() {
        if (client != null) {
            client.close();
        }
    }

    private void requireClient() {
        if (client == null) {
            throw new ReportException(
                    ReportErrorCode.STORAGE_UNAVAILABLE, "Object storage not configured", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
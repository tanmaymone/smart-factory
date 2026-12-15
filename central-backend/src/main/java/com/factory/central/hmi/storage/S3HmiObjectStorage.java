package com.factory.central.hmi.storage;

import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiException;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
public class S3HmiObjectStorage implements HmiObjectStorage {

    private final HmiProperties.ObjectStorage properties;
    private final S3Client client;

    public S3HmiObjectStorage(HmiProperties hmiProperties) {
        this.properties = hmiProperties.getObjectStorage();
        if (properties.getEndpoint().isBlank() || properties.getBucket().isBlank()) {
            this.client = null;
            return;
        }
        UrlConnectionHttpClient.Builder http = UrlConnectionHttpClient.builder()
                .connectionTimeout(java.time.Duration.ofMillis(properties.getConnectTimeoutMs()))
                .socketTimeout(java.time.Duration.ofMillis(properties.getSocketTimeoutMs()));
        S3Configuration s3Config =
                S3Configuration.builder().pathStyleAccessEnabled(properties.isPathStyle()).build();
        this.client = S3Client.builder()
                .region(Region.of(properties.getRegion()))
                .endpointOverride(URI.create(properties.getEndpoint()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())))
                .serviceConfiguration(s3Config)
                .httpClient(http.build())
                .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofMillis(properties.getCallTimeoutMs())))
                .build();
    }

    @Override
    public void putObject(String key, byte[] content, String contentType) {
        requireClient();
        try {
            client.putObject(
                    PutObjectRequest.builder()
                            .bucket(properties.getBucket())
                            .key(key)
                            .contentType(contentType)
                            .contentLength((long) content.length)
                            .build(),
                    RequestBody.fromBytes(content));
        } catch (SdkException ex) {
            throw new HmiException(HmiErrorCode.BACKGROUND_UNSUPPORTED_MEDIA, "Object storage unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public StoredObject openObject(String key) {
        requireClient();
        try {
            var response = client.getObject(
                    GetObjectRequest.builder().bucket(properties.getBucket()).key(key).build());
            String ct = response.response().contentType();
            Long len = response.response().contentLength();
            long contentLength = len == null ? -1 : len;
            String contentType = ct == null || ct.isBlank() ? "application/octet-stream" : ct;
            return new StoredObject(response, contentType, contentLength);
        } catch (NoSuchKeyException ex) {
            throw new HmiException(HmiErrorCode.BACKGROUND_NOT_FOUND, "Background not found", HttpStatus.NOT_FOUND);
        } catch (SdkException ex) {
            throw new HmiException(HmiErrorCode.BACKGROUND_NOT_FOUND, "Background not found", HttpStatus.NOT_FOUND);
        }
    }

    @Override
    public void deleteQuietly(String key) {
        if (client == null || key == null || key.isBlank()) {
            return;
        }
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(key)
                    .build());
        } catch (SdkException ignored) {
        }
    }

    @PreDestroy
    void shutdown() {
        if (client != null) {
            client.close();
        }
    }

    private void requireClient() {
        if (client == null) {
            throw new HmiException(HmiErrorCode.BACKGROUND_UNSUPPORTED_MEDIA, "Object storage not configured", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public static String backgroundKey(String siteId, String lineId, java.util.UUID versionId, java.util.UUID fileId) {
        return "hmi/" + siteId + "/" + lineId + "/" + versionId + "/" + fileId;
    }
}
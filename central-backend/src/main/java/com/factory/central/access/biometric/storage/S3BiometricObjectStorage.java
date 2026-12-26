package com.factory.central.access.biometric.storage;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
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
public class S3BiometricObjectStorage implements BiometricObjectStorage {

    private final BiometricObjectStorageProperties properties;
    private final S3Client client;

    public S3BiometricObjectStorage(BiometricObjectStorageProperties properties) {
        this.properties = properties;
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
            throw unavailable(ex);
        }
    }

    @Override
    public byte[] getObjectBytes(String key) {
        requireClient();
        try {
            return client.getObjectAsBytes(GetObjectRequest.builder()
                            .bucket(properties.getBucket())
                            .key(key)
                            .build())
                    .asByteArray();
        } catch (NoSuchKeyException ex) {
            throw new AccessException(
                    AccessErrorCode.FACE_REFERENCE_MISSING,
                    "Face reference object not found",
                    HttpStatus.FORBIDDEN);
        } catch (SdkException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public void deleteObject(String key) {
        requireClient();
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(key)
                    .build());
        } catch (SdkException ex) {
            throw unavailable(ex);
        }
    }

    @PreDestroy
    void closeClient() {
        if (client != null) {
            client.close();
        }
    }

    private void requireClient() {
        if (client == null) {
            throw new AccessException(
                    AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                    "Object storage is not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private static AccessException unavailable(SdkException ex) {
        String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        if (ex.getCause() instanceof IOException) {
            detail = ex.getCause().getMessage();
        }
        return new AccessException(
                AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                "Object storage request failed: " + detail,
                HttpStatus.SERVICE_UNAVAILABLE);
    }
}
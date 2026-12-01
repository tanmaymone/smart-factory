package com.factory.central.logbook.storage;

import com.factory.central.logbook.LogbookObjectStorageProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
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
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component
public class S3LogbookObjectStorage implements LogbookObjectStorage {

    private final LogbookObjectStorageProperties properties;
    private final S3Client client;

    public S3LogbookObjectStorage(LogbookObjectStorageProperties properties) {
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
            throw storageUnavailable(ex);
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
            String contentType = ct == null || ct.isBlank() ? "image/jpeg" : ct;
            return new StoredObject(response, contentLength, contentType);
        } catch (NoSuchKeyException ex) {
            throw evidenceNotFound(ex);
        } catch (SdkException ex) {
            throw storageUnavailable(ex);
        }
    }

    @Override
    public ObjectMetadata statObject(String key) {
        requireClient();
        try {
            var head = client.headObject(HeadObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(key)
                    .build());
            long len = head.contentLength() == null ? -1 : head.contentLength();
            String ct = head.contentType();
            return new ObjectMetadata(len, ct == null || ct.isBlank() ? "image/jpeg" : ct);
        } catch (NoSuchKeyException ex) {
            throw evidenceNotFound(ex);
        } catch (SdkException ex) {
            throw storageUnavailable(ex);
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
            throw storageUnavailable(ex);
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
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_STORAGE_UNAVAILABLE,
                    "Object storage is not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private static LogbookException evidenceNotFound(Throwable cause) {
        if (cause instanceof S3Exception s3 && s3.statusCode() == 404) {
            return new LogbookException(
                    LogbookErrorCode.EVIDENCE_NOT_FOUND, "Evidence object not found", HttpStatus.NOT_FOUND);
        }
        return new LogbookException(
                LogbookErrorCode.EVIDENCE_NOT_FOUND, "Evidence object not found", HttpStatus.NOT_FOUND);
    }

    private static LogbookException storageUnavailable(SdkException ex) {
        String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        if (ex.getCause() instanceof IOException) {
            detail = ex.getCause().getMessage();
        }
        return new LogbookException(
                LogbookErrorCode.EVIDENCE_STORAGE_UNAVAILABLE,
                "Object storage request failed: " + detail,
                HttpStatus.SERVICE_UNAVAILABLE);
    }
}
package com.factory.central.access.biometric.face;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.AuthProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import org.springframework.http.HttpStatus;

public class DeepInfraFaceMatchClient implements FaceMatchClient {

    private final AuthProperties authProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public DeepInfraFaceMatchClient(AuthProperties authProperties, ObjectMapper objectMapper) {
        this.authProperties = authProperties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(authProperties.getFace().getTimeoutMs()))
                .build();
    }

    @Override
    public double similarity(byte[] referenceImage, byte[] probeImage, String contentType) {
        String url = authProperties.getFace().getVerifyUrl();
        if (url.isBlank()) {
            throw new AccessException(
                    AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                    "Face verification provider is not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        try {
            String body = objectMapper.writeValueAsString(new FaceCompareRequest(
                    Base64.getEncoder().encodeToString(referenceImage),
                    Base64.getEncoder().encodeToString(probeImage)));
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(authProperties.getFace().getTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (!authProperties.getFace().getApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + authProperties.getFace().getApiKey());
            }
            HttpResponse<String> response =
                    httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 500) {
                throw providerUnavailable("provider returned " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode scoreNode = root.get("score");
            if (scoreNode == null || scoreNode.isNull()) {
                scoreNode = root.get("similarity");
            }
            if (scoreNode == null || scoreNode.isNull()) {
                throw new AccessException(
                        AccessErrorCode.FACE_MISMATCH, "Face comparison rejected", HttpStatus.UNAUTHORIZED);
            }
            return scoreNode.asDouble();
        } catch (AccessException ex) {
            throw ex;
        } catch (java.net.http.HttpTimeoutException ex) {
            throw new AccessException(
                    AccessErrorCode.FACE_PROVIDER_TIMEOUT,
                    "Face verification provider timed out",
                    HttpStatus.SERVICE_UNAVAILABLE);
        } catch (Exception ex) {
            throw providerUnavailable(ex.getMessage());
        }
    }

    private static AccessException providerUnavailable(String detail) {
        return new AccessException(
                AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                "Face verification provider unavailable: " + detail,
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    private record FaceCompareRequest(String image1, String image2) {}
}
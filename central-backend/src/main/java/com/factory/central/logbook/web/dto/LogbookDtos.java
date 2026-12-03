package com.factory.central.logbook.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.factory.central.logbook.web.dto.LinkedTelemetryView;

public final class LogbookDtos {

    private LogbookDtos() {}

    public record LogbookParameterResponse(
            UUID id,
            UUID equipmentId,
            String name,
            String unit,
            Double minValue,
            Double maxValue,
            boolean active,
            UUID linkedTagId,
            String linkedTagCode,
            Double discrepancyDelta,
            LinkedTelemetryView liveTelemetry) {}

    public record EquipmentByQrResponse(
            UUID id,
            String siteId,
            String lineId,
            String siteName,
            String lineName,
            String areaName,
            String businessId,
            UUID qrToken,
            String qrUrl,
            boolean active,
            List<LogbookParameterResponse> parameters) {}

    public record LogbookEquipmentResponse(
            UUID id,
            String siteId,
            String lineId,
            UUID areaId,
            String areaName,
            String siteName,
            String lineName,
            String businessId,
            UUID qrToken,
            String qrUrl,
            boolean active,
            Instant createdAt,
            Instant updatedAt,
            List<LogbookParameterResponse> parameters) {}

    public record CatalogImportResponse(
            String siteId,
            String lineId,
            int rowsProcessed,
            int areasCreated,
            int equipmentCreated,
            int equipmentUpdated,
            int parametersCreated,
            int parametersUpdated) {}

    public record UpdateLogbookParameterRequest(
            String unit,
            Double minValue,
            Double maxValue,
            Boolean active,
            UUID linkedTagId,
            Double discrepancyDelta,
            Boolean clearLinkedTag,
            Boolean clearDiscrepancyDelta) {}

    public record IssueEnrollmentTokenRequest(Integer ttlSeconds) {}

    public record EnrollmentTokenCreatedResponse(
            UUID tokenId,
            String actorId,
            String tokenPrefix,
            String enrollmentToken,
            String enrollmentUrl,
            Instant createdAt,
            Instant expiresAt) {}

    public record FieldCredentialSummaryResponse(
            UUID id,
            String actorId,
            String credentialIdBase64Url,
            String label,
            List<String> transports,
            long signCount,
            Instant createdAt,
            Instant lastUsedAt) {}

    public record EnrollmentTokenSummaryResponse(
            UUID tokenId,
            String tokenPrefix,
            String issuedBy,
            Instant createdAt,
            Instant expiresAt) {}

    public record ActorFieldCredentialsResponse(
            String actorId,
            String displayName,
            boolean hasFaceReference,
            List<FieldCredentialSummaryResponse> webauthnCredentials,
            List<EnrollmentTokenSummaryResponse> activeEnrollmentTokens) {}

    public record WebAuthnRegisterOptionsRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 256)
                    String enrollmentToken) {}

    public record WebAuthnRegisterVerifyRequest(
            String enrollmentToken,
            String label,
            String id,
            String rawId,
            String type,
            List<String> transports,
            AttestationResponsePayload response) {

        public record AttestationResponsePayload(String clientDataJSON, String attestationObject) {}
    }

    public record WebAuthnRegisterOptionsResponse(
            String challenge,
            RpDescriptor rp,
            UserDescriptor user,
            List<PubKeyCredParam> pubKeyCredParams,
            long timeout,
            String attestation,
            AuthenticatorSelection authenticatorSelection,
            List<ExcludeCredentialDescriptor> excludeCredentials,
            Instant challengeExpiresAt) {

        public record RpDescriptor(String id, String name) {}

        public record UserDescriptor(String id, String name, String displayName) {}

        public record PubKeyCredParam(String type, long alg) {}

        public record AuthenticatorSelection(
                String residentKey, boolean requireResidentKey, String userVerification) {}

        public record ExcludeCredentialDescriptor(String type, String id, List<String> transports) {}
    }
}
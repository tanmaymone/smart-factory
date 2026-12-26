package com.factory.central.access.biometric.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BiometricDtos {

    private BiometricDtos() {}

    public record LoginMethodsRequest(@NotBlank @Size(max = 255) String actorId) {}

    public record LoginMethodsResponse(String actorId, List<String> methods) {}

    public record WebAuthnLoginChallengeRequest(@Size(max = 255) String actorId) {}

    public record WebAuthnLoginChallengeResponse(
            String challengeId,
            String challenge,
            String rpId,
            long timeout,
            String userVerification,
            List<AllowCredential> allowCredentials,
            Instant challengeExpiresAt) {

        public record AllowCredential(String type, String id, List<String> transports) {}
    }

    public record WebAuthnLoginVerifyRequest(
            @NotBlank String challengeId,
            @NotBlank String id,
            @NotBlank String rawId,
            @NotBlank String type,
            @NotNull @Valid AssertionResponse response) {

        public record AssertionResponse(
                @NotBlank String clientDataJSON,
                @NotBlank String authenticatorData,
                @NotBlank String signature,
                String userHandle) {}
    }

    public record FaceChallengeRequest(@NotBlank @Size(max = 255) String actorId) {}

    public record FaceChallengeResponse(String challengeId, Instant challengeExpiresAt) {}

    public record EnrollInspectRequest(@NotBlank String enrollmentToken) {}

    public record EnrollInspectResponse(String purpose, Instant expiresAt) {}

    public record IssueEnrollmentTokenRequest(
            @Pattern(regexp = "WEBAUTHN|FACE") String purpose,
            @Pattern(regexp = "CONSOLE|FIELD") String target,
            @Min(60) @Max(900) Long ttlSeconds) {}

    public record EnrollmentTokenCreatedResponse(
            UUID id,
            String purpose,
            String tokenPrefix,
            String enrollmentToken,
            String enrollUrl,
            Instant createdAt,
            Instant expiresAt) {}

    public record EnrollmentTokenSummary(
            UUID id, String purpose, String tokenPrefix, String issuedBy, Instant expiresAt, Instant createdAt) {}

    public record WebAuthnCredentialSummary(
            UUID id,
            String actorId,
            String credentialIdBase64Url,
            String label,
            List<String> transports,
            long signCount,
            Instant createdAt,
            Instant lastUsedAt) {}

    public record BiometricCredentialListResponse(
            List<WebAuthnCredentialSummary> webauthn, boolean hasFaceReference) {}

    public record EnrollWebAuthnOptionsRequest(@NotBlank String enrollmentToken) {}

    public record EnrollWebAuthnVerifyRequest(
            @NotBlank String enrollmentToken,
            @Size(max = 120) String label,
            @NotBlank String id,
            @NotBlank String rawId,
            @NotBlank String type,
            List<String> transports,
            @NotNull @Valid AttestationResponse response) {

        public record AttestationResponse(
                @NotBlank String clientDataJSON, @NotBlank String attestationObject) {}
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

        public record AuthenticatorSelection(String residentKey, boolean requireResidentKey, String userVerification) {}

        public record ExcludeCredentialDescriptor(String type, String id, List<String> transports) {}
    }

    public record FaceEnrollResponse(boolean enrolled) {}
}
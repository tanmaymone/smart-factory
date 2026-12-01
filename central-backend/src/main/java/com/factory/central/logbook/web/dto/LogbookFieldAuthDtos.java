package com.factory.central.logbook.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class LogbookFieldAuthDtos {

    private LogbookFieldAuthDtos() {}

    public record FieldAuthChallengeRequest(@Size(max = 255) String actorId) {}

    public record FieldAuthChallengeResponse(
            String challengeId,
            String challenge,
            String rpId,
            long timeout,
            String userVerification,
            List<AllowCredentialDescriptor> allowCredentials,
            Instant challengeExpiresAt) {

        public record AllowCredentialDescriptor(String type, String id, List<String> transports) {}
    }

    public record FieldAuthVerifyRequest(
            @NotBlank @Size(max = 128) String challengeId,
            @NotBlank @Size(max = 1024) String id,
            @NotBlank @Size(max = 1024) String rawId,
            @NotBlank @Size(max = 32) String type,
            @NotNull @Valid AssertionResponsePayload response) {

        public record AssertionResponsePayload(
                @NotBlank String clientDataJSON,
                @NotBlank String authenticatorData,
                @NotBlank String signature,
                String userHandle) {}
    }

    public record FieldAuthVerifyResponse(
            String actorId,
            String displayName,
            String role,
            Instant stepUpExpiresAt,
            String csrfToken) {}
}
package com.factory.central.logbook.service;

import com.factory.central.access.AccessException;
import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.biometric.domain.EnrollmentPurpose;
import com.factory.central.access.biometric.domain.EnrollmentTarget;
import com.factory.central.access.biometric.service.BiometricCredentialService;
import com.factory.central.access.biometric.web.BiometricDtos;
import com.factory.central.logbook.support.AccessExceptionMapper;
import com.factory.central.logbook.web.dto.LogbookDtos.ActorFieldCredentialsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EnrollmentTokenCreatedResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EnrollmentTokenSummaryResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.FieldCredentialSummaryResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.IssueEnrollmentTokenRequest;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterOptionsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterVerifyRequest;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class FieldCredentialService {

    private final BiometricCredentialService biometricCredentialService;
    private final ActorLookup actorLookup;

    public FieldCredentialService(BiometricCredentialService biometricCredentialService, ActorLookup actorLookup) {
        this.biometricCredentialService = biometricCredentialService;
        this.actorLookup = actorLookup;
    }

    public EnrollmentTokenCreatedResponse issueEnrollmentToken(
            ActorContext admin, String actorId, IssueEnrollmentTokenRequest request) {
        try {
            Long ttl = request == null || request.ttlSeconds() == null ? null : request.ttlSeconds().longValue();
            BiometricDtos.EnrollmentTokenCreatedResponse created = biometricCredentialService.issueEnrollmentToken(
                    admin.actorId(),
                    actorId,
                    EnrollmentPurpose.WEBAUTHN.name(),
                    EnrollmentTarget.FIELD.name(),
                    ttl);
            return new EnrollmentTokenCreatedResponse(
                    created.id(),
                    actorId,
                    created.tokenPrefix(),
                    created.enrollmentToken(),
                    created.enrollUrl(),
                    created.createdAt(),
                    created.expiresAt());
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    public ActorFieldCredentialsResponse listFieldCredentials(String actorId) {
        try {
            ActorLookup.ActorSummary actor = actorLookup
                    .findByActorId(actorId)
                    .orElseThrow(() -> new com.factory.central.logbook.domain.LogbookException(
                            com.factory.central.logbook.domain.LogbookErrorCode.ACTOR_NOT_FOUND,
                            "Actor not found",
                            org.springframework.http.HttpStatus.NOT_FOUND));
            BiometricDtos.BiometricCredentialListResponse list = biometricCredentialService.listCredentials(actorId);
            var credentials = list.webauthn().stream()
                    .map(c -> new FieldCredentialSummaryResponse(
                            c.id(),
                            c.actorId(),
                            c.credentialIdBase64Url(),
                            c.label(),
                            c.transports(),
                            c.signCount(),
                            c.createdAt(),
                            c.lastUsedAt()))
                    .toList();
            var tokens = biometricCredentialService.listActiveTokens(actorId).stream()
                    .map(t -> new EnrollmentTokenSummaryResponse(
                            t.id(), t.tokenPrefix(), t.issuedBy(), t.createdAt(), t.expiresAt()))
                    .toList();
            return new ActorFieldCredentialsResponse(
                    actor.actorId(), actor.displayName(), list.hasFaceReference(), credentials, tokens);
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    public void revokeCredential(String actorId, UUID credentialId) {
        try {
            biometricCredentialService.revokeCredential(actorId, credentialId);
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    public WebAuthnRegisterOptionsResponse registerOptions(String enrollmentToken) {
        try {
            return mapOptions(biometricCredentialService.registerOptions(enrollmentToken));
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    public FieldCredentialSummaryResponse registerVerify(WebAuthnRegisterVerifyRequest request) {
        try {
            BiometricDtos.EnrollWebAuthnVerifyRequest verify = new BiometricDtos.EnrollWebAuthnVerifyRequest(
                    request.enrollmentToken(),
                    request.label(),
                    request.id(),
                    request.rawId(),
                    request.type(),
                    request.transports(),
                    new BiometricDtos.EnrollWebAuthnVerifyRequest.AttestationResponse(
                            request.response().clientDataJSON(), request.response().attestationObject()));
            BiometricDtos.WebAuthnCredentialSummary summary = biometricCredentialService.registerVerify(verify);
            return new FieldCredentialSummaryResponse(
                    summary.id(),
                    summary.actorId(),
                    summary.credentialIdBase64Url(),
                    summary.label(),
                    summary.transports(),
                    summary.signCount(),
                    summary.createdAt(),
                    summary.lastUsedAt());
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    private static WebAuthnRegisterOptionsResponse mapOptions(BiometricDtos.WebAuthnRegisterOptionsResponse options) {
        return new WebAuthnRegisterOptionsResponse(
                options.challenge(),
                new WebAuthnRegisterOptionsResponse.RpDescriptor(options.rp().id(), options.rp().name()),
                new WebAuthnRegisterOptionsResponse.UserDescriptor(
                        options.user().id(), options.user().name(), options.user().displayName()),
                options.pubKeyCredParams().stream()
                        .map(p -> new WebAuthnRegisterOptionsResponse.PubKeyCredParam(p.type(), p.alg()))
                        .toList(),
                options.timeout(),
                options.attestation(),
                new WebAuthnRegisterOptionsResponse.AuthenticatorSelection(
                        options.authenticatorSelection().residentKey(),
                        options.authenticatorSelection().requireResidentKey(),
                        options.authenticatorSelection().userVerification()),
                options.excludeCredentials().stream()
                        .map(e -> new WebAuthnRegisterOptionsResponse.ExcludeCredentialDescriptor(
                                e.type(), e.id(), e.transports()))
                        .toList(),
                options.challengeExpiresAt());
    }
}
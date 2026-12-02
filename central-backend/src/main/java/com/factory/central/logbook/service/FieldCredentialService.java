package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.TokenHashing;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.ActorWebAuthnCredential;
import com.factory.central.logbook.domain.LogbookCredentialEnrollmentToken;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.ActorFaceReferenceRepository;
import com.factory.central.logbook.persistence.ActorWebAuthnCredentialRepository;
import com.factory.central.logbook.persistence.LogbookCredentialEnrollmentTokenRepository;
import com.factory.central.logbook.web.dto.LogbookDtos;
import com.factory.central.logbook.web.dto.LogbookDtos.ActorFieldCredentialsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EnrollmentTokenCreatedResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EnrollmentTokenSummaryResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.FieldCredentialSummaryResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.IssueEnrollmentTokenRequest;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterOptionsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterVerifyRequest;
import com.factory.central.logbook.webauthn.WebAuthnRegistrationVerifier;
import com.factory.central.logbook.webauthn.WebAuthnRegistrationVerifier.VerifiedRegistration;
import com.webauthn4j.util.Base64UrlUtil;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FieldCredentialService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ActorLookup actorLookup;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final ActorFaceReferenceRepository faceReferenceRepository;
    private final LogbookCredentialEnrollmentTokenRepository enrollmentTokenRepository;
    private final LogbookIdGenerator idGenerator;
    private final LogbookProperties properties;
    private final WebAuthnRegistrationVerifier registrationVerifier;
    private final LogbookAuditService auditService;
    private final Clock clock;

    public FieldCredentialService(
            ActorLookup actorLookup,
            ActorWebAuthnCredentialRepository credentialRepository,
            ActorFaceReferenceRepository faceReferenceRepository,
            LogbookCredentialEnrollmentTokenRepository enrollmentTokenRepository,
            LogbookIdGenerator idGenerator,
            LogbookProperties properties,
            WebAuthnRegistrationVerifier registrationVerifier,
            LogbookAuditService auditService,
            Clock clock) {
        this.actorLookup = actorLookup;
        this.credentialRepository = credentialRepository;
        this.faceReferenceRepository = faceReferenceRepository;
        this.enrollmentTokenRepository = enrollmentTokenRepository;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.registrationVerifier = registrationVerifier;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public EnrollmentTokenCreatedResponse issueEnrollmentToken(
            ActorContext admin, String actorId, IssueEnrollmentTokenRequest request) {
        ActorLookup.ActorSummary actor = requireActor(actorId);
        if (!actor.enabled()) {
            throw new LogbookException(
                    LogbookErrorCode.ACTOR_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
        }
        long ttl = request == null || request.ttlSeconds() == null
                ? properties.getEnrollment().getTokenTtlSeconds()
                : request.ttlSeconds();
        String rawToken = newEnrollmentToken();
        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(ttl);
        String hash = TokenHashing.sha256Hex(rawToken);
        String prefix = rawToken.length() <= 16 ? rawToken : rawToken.substring(0, 16);
        UUID tokenId = idGenerator.newId();
        enrollmentTokenRepository.save(new LogbookCredentialEnrollmentToken(
                tokenId, actor.actorId(), hash, prefix, admin.actorId(), now, expiresAt));
        auditService.record(
                "field_credential",
                "ENROLLMENT_TOKEN_ISSUED",
                null,
                null,
                tokenId.toString(),
                admin.actorId(),
                "Issued field credential enrollment token for " + actor.actorId(),
                Map.of("actorId", actor.actorId(), "tokenPrefix", prefix));
        return new EnrollmentTokenCreatedResponse(
                tokenId,
                actor.actorId(),
                prefix,
                rawToken,
                enrollmentUrl(rawToken),
                now,
                expiresAt);
    }

    @Transactional(readOnly = true)
    public ActorFieldCredentialsResponse listFieldCredentials(String actorId) {
        ActorLookup.ActorSummary actor = requireActor(actorId);
        Instant now = clock.instant();
        List<FieldCredentialSummaryResponse> credentials =
                credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).stream()
                        .map(this::toCredentialSummary)
                        .toList();
        List<EnrollmentTokenSummaryResponse> tokens = enrollmentTokenRepository
                .findActiveByActorId(actor.actorId(), now)
                .stream()
                .map(t -> new EnrollmentTokenSummaryResponse(
                        t.getId(), t.getTokenPrefix(), t.getIssuedBy(), t.getCreatedAt(), t.getExpiresAt()))
                .toList();
        boolean hasFace = faceReferenceRepository.existsById(actor.actorId());
        return new ActorFieldCredentialsResponse(
                actor.actorId(), actor.displayName(), hasFace, credentials, tokens);
    }

    @Transactional
    public void revokeCredential(String actorId, UUID credentialId) {
        requireActor(actorId);
        ActorWebAuthnCredential credential = credentialRepository
                .findByActorIdAndId(actorId, credentialId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.CREDENTIAL_NOT_FOUND,
                        "Field credential not found",
                        HttpStatus.NOT_FOUND));
        credentialRepository.delete(credential);
        auditService.recordCurrentActor(
                "field_credential",
                "CREDENTIAL_REVOKED",
                null,
                null,
                credentialId.toString(),
                "Revoked field credential for " + actorId,
                Map.of("actorId", actorId, "credentialId", credentialId.toString()));
    }

    @Transactional
    public WebAuthnRegisterOptionsResponse registerOptions(String enrollmentToken) {
        LogbookCredentialEnrollmentToken token = requirePendingToken(enrollmentToken);
        ActorLookup.ActorSummary actor = requireActor(token.getActorId());
        byte[] challenge = randomBytes(32);
        byte[] userHandle = token.getPendingUserHandle();
        if (userHandle == null) {
            userHandle = randomBytes(32);
            token.setPendingUserHandle(userHandle);
        }
        Instant now = clock.instant();
        token.setPendingChallenge(challenge);
        token.setChallengeExpiresAt(now.plusSeconds(properties.getWebauthn().getChallengeTtlSeconds()));
        enrollmentTokenRepository.save(token);
        List<LogbookDtos.WebAuthnRegisterOptionsResponse.ExcludeCredentialDescriptor> exclude =
                credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).stream()
                        .map(c -> new LogbookDtos.WebAuthnRegisterOptionsResponse.ExcludeCredentialDescriptor(
                                "public-key",
                                Base64UrlUtil.encodeToString(c.getCredentialId()),
                                parseTransports(c.getTransports())))
                        .toList();
        return new WebAuthnRegisterOptionsResponse(
                Base64UrlUtil.encodeToString(challenge),
                new WebAuthnRegisterOptionsResponse.RpDescriptor(
                        properties.getWebauthn().getRpId(), properties.getWebauthn().getRpName()),
                new WebAuthnRegisterOptionsResponse.UserDescriptor(
                        Base64UrlUtil.encodeToString(userHandle), actor.actorId(), actor.displayName()),
                List.of(
                        new WebAuthnRegisterOptionsResponse.PubKeyCredParam("public-key", -7),
                        new WebAuthnRegisterOptionsResponse.PubKeyCredParam("public-key", -257)),
                properties.getWebauthn().getChallengeTtlSeconds() * 1000L,
                "none",
                new WebAuthnRegisterOptionsResponse.AuthenticatorSelection("preferred", false, "required"),
                exclude,
                token.getChallengeExpiresAt());
    }

    @Transactional
    public FieldCredentialSummaryResponse registerVerify(WebAuthnRegisterVerifyRequest request) {
        LogbookCredentialEnrollmentToken token = requirePendingToken(request.enrollmentToken());
        if (token.getPendingChallenge() == null || token.getChallengeExpiresAt() == null) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_MISSING,
                    "Registration challenge was not issued",
                    HttpStatus.BAD_REQUEST);
        }
        Instant now = clock.instant();
        if (token.getChallengeExpiresAt().isBefore(now)) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_EXPIRED,
                    "Registration challenge expired",
                    HttpStatus.GONE);
        }
        byte[] rawId;
        try {
            rawId = Base64UrlUtil.decode(request.rawId());
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_ATTESTATION_INVALID,
                    "WebAuthn rawId is invalid",
                    HttpStatus.BAD_REQUEST);
        }
        VerifiedRegistration verified = registrationVerifier.verify(
                token.getPendingChallenge(),
                request.response().clientDataJSON(),
                request.response().attestationObject(),
                rawId);
        if (credentialRepository.existsByCredentialId(verified.credentialId())) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CREDENTIAL_EXISTS,
                    "WebAuthn credential already registered",
                    HttpStatus.CONFLICT);
        }
        int consumed = enrollmentTokenRepository.consumePendingToken(token.getId(), now);
        if (consumed != 1) {
            throw new LogbookException(
                    LogbookErrorCode.ENROLLMENT_TOKEN_CONSUMED,
                    "Enrollment token is no longer valid",
                    HttpStatus.CONFLICT);
        }
        String transports = request.transports() == null ? null : String.join(",", request.transports());
        ActorWebAuthnCredential saved = credentialRepository.save(new ActorWebAuthnCredential(
                idGenerator.newId(),
                token.getActorId(),
                token.getPendingUserHandle(),
                verified.credentialId(),
                verified.publicKeyCose(),
                verified.signCount(),
                transports,
                request.label(),
                now));
        auditService.record(
                "field_credential",
                "CREDENTIAL_REGISTERED",
                null,
                null,
                saved.getId().toString(),
                token.getActorId(),
                "Registered field WebAuthn credential",
                Map.of("actorId", token.getActorId(), "credentialId", saved.getId().toString()));
        return toCredentialSummary(saved);
    }

    private LogbookCredentialEnrollmentToken requirePendingToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.ENROLLMENT_TOKEN_INVALID,
                    "Enrollment token is invalid",
                    HttpStatus.UNAUTHORIZED);
        }
        String hash = TokenHashing.sha256Hex(rawToken.trim());
        LogbookCredentialEnrollmentToken token = enrollmentTokenRepository
                .findByTokenHash(hash)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.ENROLLMENT_TOKEN_INVALID,
                        "Enrollment token is invalid",
                        HttpStatus.UNAUTHORIZED));
        Instant now = clock.instant();
        if (token.getConsumedAt() != null) {
            throw new LogbookException(
                    LogbookErrorCode.ENROLLMENT_TOKEN_CONSUMED,
                    "Enrollment token already consumed",
                    HttpStatus.CONFLICT);
        }
        if (!token.getExpiresAt().isAfter(now)) {
            throw new LogbookException(
                    LogbookErrorCode.ENROLLMENT_TOKEN_EXPIRED,
                    "Enrollment token expired",
                    HttpStatus.GONE);
        }
        return token;
    }

    private ActorLookup.ActorSummary requireActor(String actorId) {
        return actorLookup
                .findByActorId(actorId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND));
    }

    private FieldCredentialSummaryResponse toCredentialSummary(ActorWebAuthnCredential credential) {
        return new FieldCredentialSummaryResponse(
                credential.getId(),
                credential.getActorId(),
                Base64UrlUtil.encodeToString(credential.getCredentialId()),
                credential.getLabel(),
                parseTransports(credential.getTransports()),
                credential.getSignCount(),
                credential.getCreatedAt(),
                credential.getLastUsedAt());
    }

    private static List<String> parseTransports(String transports) {
        if (transports == null || transports.isBlank()) {
            return List.of();
        }
        String[] parts = transports.split(",");
        List<String> out = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return List.copyOf(out);
    }

    private static String newEnrollmentToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).toLowerCase(Locale.ROOT);
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private String enrollmentUrl(String rawToken) {
        String base = properties.getPublicBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/round/sign-in?enroll=" + rawToken;
    }
}
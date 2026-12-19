package com.factory.central.access.biometric.service;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.AuthProperties;
import com.factory.central.access.TokenHashing;
import com.factory.central.access.biometric.AccessIdGenerator;
import com.factory.central.access.biometric.BiometricCredentialAuditEvent;
import com.factory.central.access.biometric.domain.ActorFaceReference;
import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
import com.factory.central.access.biometric.domain.BiometricEnrollmentToken;
import com.factory.central.access.biometric.domain.EnrollmentPurpose;
import com.factory.central.access.biometric.domain.EnrollmentTarget;
import com.factory.central.access.biometric.persistence.ActorFaceReferenceRepository;
import com.factory.central.access.biometric.persistence.ActorWebAuthnCredentialRepository;
import com.factory.central.access.biometric.persistence.BiometricEnrollmentTokenRepository;
import com.factory.central.access.biometric.storage.BiometricObjectStorage;
import com.factory.central.access.biometric.web.BiometricDtos;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationVerifier;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationVerifier.VerifiedRegistration;
import com.webauthn4j.util.Base64UrlUtil;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BiometricCredentialService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long MAX_FACE_BYTES = 2_000_000L;

    private final ActorLookup actorLookup;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final ActorFaceReferenceRepository faceReferenceRepository;
    private final BiometricEnrollmentTokenRepository enrollmentTokenRepository;
    private final AccessIdGenerator idGenerator;
    private final AuthProperties authProperties;
    private final BiometricLoginPolicy loginPolicy;
    private final WebAuthnRegistrationVerifier registrationVerifier;
    private final BiometricObjectStorage objectStorage;
    private final BiometricCredentialAuditPublisher auditPublisher;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public BiometricCredentialService(
            ActorLookup actorLookup,
            ActorWebAuthnCredentialRepository credentialRepository,
            ActorFaceReferenceRepository faceReferenceRepository,
            BiometricEnrollmentTokenRepository enrollmentTokenRepository,
            AccessIdGenerator idGenerator,
            AuthProperties authProperties,
            BiometricLoginPolicy loginPolicy,
            WebAuthnRegistrationVerifier registrationVerifier,
            BiometricObjectStorage objectStorage,
            BiometricCredentialAuditPublisher auditPublisher,
            Clock clock,
            TransactionTemplate transactionTemplate) {
        this.actorLookup = actorLookup;
        this.credentialRepository = credentialRepository;
        this.faceReferenceRepository = faceReferenceRepository;
        this.enrollmentTokenRepository = enrollmentTokenRepository;
        this.idGenerator = idGenerator;
        this.authProperties = authProperties;
        this.loginPolicy = loginPolicy;
        this.registrationVerifier = registrationVerifier;
        this.objectStorage = objectStorage;
        this.auditPublisher = auditPublisher;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional
    public BiometricDtos.EnrollmentTokenCreatedResponse issueEnrollmentToken(
            String adminActorId, String actorId, String purpose, String target, Long ttlSeconds) {
        String normalizedPurpose = purpose == null ? EnrollmentPurpose.WEBAUTHN.name() : purpose.trim();
        String normalizedTarget = target == null ? EnrollmentTarget.CONSOLE.name() : target.trim();
        if (EnrollmentPurpose.FACE.name().equals(normalizedPurpose) && !loginPolicy.faceEnabled()) {
            throw faceUnavailable();
        }
        if (EnrollmentTarget.FIELD.name().equals(normalizedTarget)
                && EnrollmentPurpose.FACE.name().equals(normalizedPurpose)) {
            throw validationFailed("FIELD face enrollment is not supported");
        }
        ActorLookup.ActorSummary actor = requireActor(actorId);
        if (!actor.enabled()) {
            throw disabled();
        }
        long ttl = ttlSeconds == null ? authProperties.getEnrollment().getTokenTtlSeconds() : ttlSeconds;
        String rawToken = newEnrollmentToken();
        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(ttl);
        UUID tokenId = idGenerator.newId();
        String prefix = rawToken.length() <= 16 ? rawToken : rawToken.substring(0, 16);
        enrollmentTokenRepository.save(new BiometricEnrollmentToken(
                tokenId,
                actor.actorId(),
                TokenHashing.sha256Hex(rawToken),
                prefix,
                adminActorId,
                normalizedPurpose,
                now,
                expiresAt));
        auditPublisher.publish(new BiometricCredentialAuditEvent(
                actor.actorId(),
                adminActorId,
                "ENROLLMENT_TOKEN_ISSUED",
                tokenId.toString(),
                "Issued enrollment token",
                Map.of("actorId", actor.actorId(), "purpose", normalizedPurpose, "tokenPrefix", prefix)));
        return new BiometricDtos.EnrollmentTokenCreatedResponse(
                tokenId, normalizedPurpose, prefix, rawToken, enrollUrl(normalizedTarget, rawToken), now, expiresAt);
    }

    @Transactional(readOnly = true)
    public BiometricDtos.BiometricCredentialListResponse listCredentials(String actorId) {
        requireActor(actorId);
        List<BiometricDtos.WebAuthnCredentialSummary> webauthn =
                credentialRepository.findByActorIdOrderByCreatedAtDesc(actorId).stream()
                        .map(this::toSummary)
                        .toList();
        return new BiometricDtos.BiometricCredentialListResponse(
                webauthn, faceReferenceRepository.existsById(actorId));
    }

    @Transactional(readOnly = true)
    public List<BiometricDtos.EnrollmentTokenSummary> listActiveTokens(String actorId) {
        requireActor(actorId);
        Instant now = clock.instant();
        return enrollmentTokenRepository.findActiveByActorId(actorId, now).stream()
                .map(t -> new BiometricDtos.EnrollmentTokenSummary(
                        t.getId(),
                        t.getPurpose(),
                        t.getTokenPrefix(),
                        t.getIssuedBy(),
                        t.getExpiresAt(),
                        t.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void revokeToken(String actorId, UUID tokenId) {
        requireActor(actorId);
        BiometricEnrollmentToken token = enrollmentTokenRepository
                .findById(tokenId)
                .filter(t -> actorId.equals(t.getActorId()))
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.ENROLLMENT_TOKEN_INVALID,
                        "Enrollment token is invalid",
                        HttpStatus.UNAUTHORIZED));
        token.setRevokedAt(clock.instant());
        enrollmentTokenRepository.save(token);
    }

    @Transactional
    public void revokeCredential(String actorId, UUID credentialId) {
        requireActor(actorId);
        ActorWebAuthnCredential credential = credentialRepository
                .findByActorIdAndId(actorId, credentialId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.CREDENTIAL_NOT_FOUND,
                        "Credential not found",
                        HttpStatus.NOT_FOUND));
        credentialRepository.delete(credential);
        auditPublisher.publish(new BiometricCredentialAuditEvent(
                actorId,
                actorId,
                "CREDENTIAL_REVOKED",
                credentialId.toString(),
                "Revoked WebAuthn credential",
                Map.of("actorId", actorId, "credentialId", credentialId.toString())));
    }

    public void revokeFace(String actorId) {
        String objectKey = transactionTemplate.execute(status -> deleteFaceReferenceRow(actorId));
        if (objectKey != null) {
            objectStorage.deleteObject(objectKey);
        }
    }

    private String deleteFaceReferenceRow(String actorId) {
        requireActor(actorId);
        return faceReferenceRepository
                .findById(actorId)
                .map(ref -> {
                    faceReferenceRepository.delete(ref);
                    return ref.getObjectKey();
                })
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public BiometricDtos.EnrollInspectResponse inspectEnrollmentToken(String rawToken) {
        BiometricEnrollmentToken token = requireActiveToken(rawToken);
        if (EnrollmentPurpose.FACE.name().equals(token.getPurpose()) && !loginPolicy.faceEnabled()) {
            throw faceUnavailable();
        }
        ActorLookup.ActorSummary actor = requireActor(token.getActorId());
        if (!actor.enabled()) {
            throw disabled();
        }
        return new BiometricDtos.EnrollInspectResponse(token.getPurpose(), token.getExpiresAt());
    }

    @Transactional
    public BiometricDtos.WebAuthnRegisterOptionsResponse registerOptions(String enrollmentToken) {
        BiometricEnrollmentToken token = requireActiveTokenForPurpose(enrollmentToken, EnrollmentPurpose.WEBAUTHN);
        ActorLookup.ActorSummary actor = requireActor(token.getActorId());
        byte[] challenge = randomBytes(32);
        byte[] userHandle = token.getPendingUserHandle();
        if (userHandle == null) {
            userHandle = randomBytes(32);
            token.setPendingUserHandle(userHandle);
        }
        Instant now = clock.instant();
        token.setPendingChallenge(challenge);
        token.setChallengeExpiresAt(now.plusSeconds(authProperties.getWebauthn().getChallengeTtlSeconds()));
        enrollmentTokenRepository.save(token);
        var exclude = credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).stream()
                .map(c -> new BiometricDtos.WebAuthnRegisterOptionsResponse.ExcludeCredentialDescriptor(
                        "public-key",
                        Base64UrlUtil.encodeToString(c.getCredentialId()),
                        parseTransports(c.getTransports())))
                .toList();
        return new BiometricDtos.WebAuthnRegisterOptionsResponse(
                Base64UrlUtil.encodeToString(challenge),
                new BiometricDtos.WebAuthnRegisterOptionsResponse.RpDescriptor(
                        authProperties.getWebauthn().getRpId(), authProperties.getWebauthn().getRpName()),
                new BiometricDtos.WebAuthnRegisterOptionsResponse.UserDescriptor(
                        Base64UrlUtil.encodeToString(userHandle), actor.actorId(), actor.displayName()),
                List.of(
                        new BiometricDtos.WebAuthnRegisterOptionsResponse.PubKeyCredParam("public-key", -7),
                        new BiometricDtos.WebAuthnRegisterOptionsResponse.PubKeyCredParam("public-key", -257)),
                authProperties.getWebauthn().getChallengeTtlSeconds() * 1000L,
                "none",
                new BiometricDtos.WebAuthnRegisterOptionsResponse.AuthenticatorSelection(
                        "preferred", false, "required"),
                exclude,
                token.getChallengeExpiresAt());
    }

    @Transactional
    public BiometricDtos.WebAuthnCredentialSummary registerVerify(BiometricDtos.EnrollWebAuthnVerifyRequest request) {
        BiometricEnrollmentToken token = requireActiveTokenForPurpose(request.enrollmentToken(), EnrollmentPurpose.WEBAUTHN);
        if (token.getPendingChallenge() == null || token.getChallengeExpiresAt() == null) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_CHALLENGE_MISSING,
                    "Registration challenge was not issued",
                    HttpStatus.BAD_REQUEST);
        }
        Instant now = clock.instant();
        if (token.getChallengeExpiresAt().isBefore(now)) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_CHALLENGE_EXPIRED,
                    "Registration challenge expired",
                    HttpStatus.GONE);
        }
        byte[] rawId = decodeRawId(request.rawId());
        VerifiedRegistration verified = registrationVerifier.verify(
                token.getPendingChallenge(),
                request.response().clientDataJSON(),
                request.response().attestationObject(),
                rawId);
        if (credentialRepository.existsByCredentialId(verified.credentialId())) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_CREDENTIAL_EXISTS,
                    "WebAuthn credential already registered",
                    HttpStatus.CONFLICT);
        }
        requireActorEnabled(token.getActorId());
        int consumed = enrollmentTokenRepository.consumePendingToken(
                token.getId(), now, EnrollmentPurpose.WEBAUTHN.name());
        if (consumed != 1) {
            throw tokenConsumed();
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
        auditPublisher.publish(new BiometricCredentialAuditEvent(
                token.getActorId(),
                token.getActorId(),
                "CREDENTIAL_REGISTERED",
                saved.getId().toString(),
                "Registered WebAuthn credential",
                Map.of("actorId", token.getActorId(), "credentialId", saved.getId().toString())));
        return toSummary(saved);
    }

    private BiometricDtos.WebAuthnCredentialSummary toSummary(ActorWebAuthnCredential credential) {
        return new BiometricDtos.WebAuthnCredentialSummary(
                credential.getId(),
                credential.getActorId(),
                Base64UrlUtil.encodeToString(credential.getCredentialId()),
                credential.getLabel(),
                parseTransports(credential.getTransports()),
                credential.getSignCount(),
                credential.getCreatedAt(),
                credential.getLastUsedAt());
    }

    public BiometricDtos.FaceEnrollResponse enrollFace(String rawToken, byte[] image, String contentType) {
        validateFaceImage(image, contentType);
        boolean priorReadOnly = transactionTemplate.isReadOnly();
        transactionTemplate.setReadOnly(true);
        FaceEnrollPrepared prepared;
        try {
            prepared = transactionTemplate.execute(status -> {
                BiometricEnrollmentToken token =
                        requireActiveTokenForPurpose(rawToken, EnrollmentPurpose.FACE);
                requireActorEnabled(token.getActorId());
                return new FaceEnrollPrepared(token.getId(), token.getActorId());
            });
        } finally {
            transactionTemplate.setReadOnly(priorReadOnly);
        }
        if (prepared == null) {
            throw invalidToken();
        }
        String objectKey = "biometric/face/" + prepared.actorId() + "/" + idGenerator.newId() + ".jpg";
        objectStorage.putObject(objectKey, image, contentType);
        try {
            FaceEnrollPrepared commit = prepared;
            transactionTemplate.executeWithoutResult(
                    status -> persistFaceEnrollment(commit.tokenId(), commit.actorId(), objectKey, contentType, image));
        } catch (RuntimeException ex) {
            objectStorage.deleteObject(objectKey);
            throw ex;
        }
        return new BiometricDtos.FaceEnrollResponse(true);
    }

    private void persistFaceEnrollment(
            UUID tokenId, String actorId, String objectKey, String contentType, byte[] image) {
        requireActorEnabled(actorId);
        Instant now = clock.instant();
        int consumed = enrollmentTokenRepository.consumeTokenCas(tokenId, now, EnrollmentPurpose.FACE.name());
        if (consumed != 1) {
            throw resolveTokenCasFailure(tokenId);
        }
        String sha256 = sha256Hex(image);
        faceReferenceRepository.save(new ActorFaceReference(
                actorId, objectKey, contentType, sha256, actorId, now));
        auditPublisher.publish(new BiometricCredentialAuditEvent(
                actorId,
                actorId,
                "FACE_ENROLLED",
                actorId,
                "Enrolled face reference",
                Map.of("actorId", actorId, "objectKey", objectKey)));
    }

    private record FaceEnrollPrepared(UUID tokenId, String actorId) {}

    BiometricEnrollmentToken requireActiveToken(String rawToken) {
        return loadToken(rawToken, null);
    }

    BiometricEnrollmentToken requireActiveTokenForPurpose(String rawToken, EnrollmentPurpose purpose) {
        BiometricEnrollmentToken token = loadToken(rawToken, purpose);
        if (purpose != null && !purpose.name().equals(token.getPurpose())) {
            throw new AccessException(
                    AccessErrorCode.ENROLLMENT_TOKEN_PURPOSE_MISMATCH,
                    "Enrollment token purpose mismatch",
                    HttpStatus.BAD_REQUEST);
        }
        return token;
    }

    private BiometricEnrollmentToken loadToken(String rawToken, EnrollmentPurpose expectedPurpose) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        BiometricEnrollmentToken token = enrollmentTokenRepository
                .findByTokenHash(TokenHashing.sha256Hex(rawToken.trim()))
                .orElseThrow(BiometricCredentialService::invalidToken);
        Instant now = clock.instant();
        if (token.getRevokedAt() != null) {
            throw new AccessException(
                    AccessErrorCode.ENROLLMENT_TOKEN_REVOKED,
                    "Enrollment token revoked",
                    HttpStatus.UNAUTHORIZED);
        }
        if (token.getConsumedAt() != null) {
            throw tokenConsumed();
        }
        if (!token.getExpiresAt().isAfter(now)) {
            throw new AccessException(
                    AccessErrorCode.ENROLLMENT_TOKEN_EXPIRED,
                    "Enrollment token expired",
                    HttpStatus.GONE);
        }
        if (expectedPurpose != null && !expectedPurpose.name().equals(token.getPurpose())) {
            throw new AccessException(
                    AccessErrorCode.ENROLLMENT_TOKEN_PURPOSE_MISMATCH,
                    "Enrollment token purpose mismatch",
                    HttpStatus.BAD_REQUEST);
        }
        return token;
    }

    private AccessException resolveTokenCasFailure(UUID tokenId) {
        BiometricEnrollmentToken token =
                enrollmentTokenRepository.findById(tokenId).orElseThrow(BiometricCredentialService::invalidToken);
        if (token.getRevokedAt() != null) {
            return new AccessException(
                    AccessErrorCode.ENROLLMENT_TOKEN_REVOKED,
                    "Enrollment token revoked",
                    HttpStatus.UNAUTHORIZED);
        }
        if (token.getConsumedAt() != null) {
            return tokenConsumed();
        }
        return new AccessException(
                AccessErrorCode.ENROLLMENT_TOKEN_EXPIRED,
                "Enrollment token expired",
                HttpStatus.GONE);
    }

    private void requireActorEnabled(String actorId) {
        ActorLookup.ActorSummary actor = requireActor(actorId);
        if (!actor.enabled()) {
            throw disabled();
        }
    }

    private ActorLookup.ActorSummary requireActor(String actorId) {
        return actorLookup
                .findByActorId(actorId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.INVALID_CREDENTIALS, "Invalid username or password", HttpStatus.UNAUTHORIZED));
    }

    private static void validateFaceImage(byte[] image, String contentType) {
        if (image == null || image.length == 0 || image.length > MAX_FACE_BYTES) {
            throw validationFailed("Face image must be 1 byte to 2MB");
        }
        if (contentType == null
                || (!contentType.equals("image/jpeg") && !contentType.equals("image/png"))) {
            throw validationFailed("Face image must be image/jpeg or image/png");
        }
    }

    private String enrollUrl(String target, String rawToken) {
        String base = authProperties.getPublicBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String path = EnrollmentTarget.FIELD.name().equals(target) ? "/round/sign-in?enroll=" : "/login?enroll=";
        return base + path + rawToken;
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

    private static byte[] decodeRawId(String rawId) {
        try {
            return Base64UrlUtil.decode(rawId);
        } catch (Exception ex) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_ATTESTATION_INVALID,
                    "WebAuthn rawId is invalid",
                    HttpStatus.BAD_REQUEST);
        }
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

    private static AccessException invalidToken() {
        return new AccessException(
                AccessErrorCode.ENROLLMENT_TOKEN_INVALID, "Enrollment token is invalid", HttpStatus.UNAUTHORIZED);
    }

    private static AccessException tokenConsumed() {
        return new AccessException(
                AccessErrorCode.ENROLLMENT_TOKEN_CONSUMED,
                "Enrollment token already consumed",
                HttpStatus.CONFLICT);
    }

    private static AccessException disabled() {
        return new AccessException(AccessErrorCode.ACCOUNT_DISABLED, "Account is disabled", HttpStatus.FORBIDDEN);
    }

    private static AccessException faceUnavailable() {
        return new AccessException(
                AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                "Face verification provider is not configured",
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static AccessException validationFailed(String message) {
        return new AccessException(
                AccessErrorCode.VALIDATION_FAILED, message, HttpStatus.BAD_REQUEST);
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
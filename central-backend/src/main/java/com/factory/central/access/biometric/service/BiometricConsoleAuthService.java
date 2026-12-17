package com.factory.central.access.biometric.service;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.AuthProperties;
import com.factory.central.access.AuthService;
import com.factory.central.access.AuthUserResponse;
import com.factory.central.access.LoginMethod;
import com.factory.central.access.biometric.BiometricChallengeStore;
import com.factory.central.access.biometric.BiometricChallengeStore.ConsumedChallenge;
import com.factory.central.access.biometric.BiometricChallengeStore.IssuedChallenge;
import com.factory.central.access.biometric.domain.ActorFaceReference;
import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
import com.factory.central.access.biometric.domain.ChallengeKind;
import com.factory.central.access.biometric.face.FaceMatchClient;
import com.factory.central.access.biometric.persistence.ActorFaceReferenceRepository;
import com.factory.central.access.biometric.persistence.ActorWebAuthnCredentialRepository;
import com.factory.central.access.biometric.storage.BiometricObjectStorage;
import com.factory.central.access.biometric.web.BiometricDtos;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionVerifier;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionVerifier.VerifiedAssertion;
import com.webauthn4j.util.Base64UrlUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BiometricConsoleAuthService {

    private final BiometricLoginPolicy loginPolicy;
    private final ActorLookup actorLookup;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final ActorFaceReferenceRepository faceReferenceRepository;
    private final BiometricChallengeStore challengeStore;
    private final WebAuthnAssertionVerifier assertionVerifier;
    private final FaceMatchClient faceMatchClient;
    private final BiometricObjectStorage objectStorage;
    private final AuthService authService;
    private final BiometricCredentialService credentialService;
    private final AuthProperties authProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BiometricConsoleAuthService(
            BiometricLoginPolicy loginPolicy,
            ActorLookup actorLookup,
            ActorWebAuthnCredentialRepository credentialRepository,
            ActorFaceReferenceRepository faceReferenceRepository,
            BiometricChallengeStore challengeStore,
            WebAuthnAssertionVerifier assertionVerifier,
            FaceMatchClient faceMatchClient,
            BiometricObjectStorage objectStorage,
            AuthService authService,
            BiometricCredentialService credentialService,
            AuthProperties authProperties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.loginPolicy = loginPolicy;
        this.actorLookup = actorLookup;
        this.credentialRepository = credentialRepository;
        this.faceReferenceRepository = faceReferenceRepository;
        this.challengeStore = challengeStore;
        this.assertionVerifier = assertionVerifier;
        this.faceMatchClient = faceMatchClient;
        this.objectStorage = objectStorage;
        this.authService = authService;
        this.credentialService = credentialService;
        this.authProperties = authProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public BiometricDtos.LoginMethodsResponse loginMethods(BiometricDtos.LoginMethodsRequest request) {
        String actorId = request.actorId().trim();
        return new BiometricDtos.LoginMethodsResponse(actorId, loginPolicy.loginMethods(actorId));
    }

    public BiometricDtos.WebAuthnLoginChallengeResponse webauthnChallenge(
            BiometricDtos.WebAuthnLoginChallengeRequest request) {
        Optional<String> actorId = Optional.ofNullable(request == null ? null : request.actorId())
                .map(String::trim)
                .filter(s -> !s.isEmpty());
        if (actorId.isPresent()) {
            ActorLookup.ActorSummary actor = actorLookup
                    .findByActorId(actorId.get())
                    .orElseThrow(() -> invalidCredentials());
            if (!actor.enabled()) {
                throw disabled();
            }
            if (credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).isEmpty()) {
                throw new AccessException(
                        AccessErrorCode.WEBAUTHN_CREDENTIAL_UNKNOWN,
                        "WebAuthn credential unknown",
                        HttpStatus.UNAUTHORIZED);
            }
        }
        IssuedChallenge issued = challengeStore.issue(ChallengeKind.WEBAUTHN_LOGIN, actorId);
        List<BiometricDtos.WebAuthnLoginChallengeResponse.AllowCredential> allow = new ArrayList<>();
        if (actorId.isPresent()) {
            for (ActorWebAuthnCredential credential :
                    credentialRepository.findByActorIdOrderByCreatedAtDesc(actorId.get())) {
                allow.add(new BiometricDtos.WebAuthnLoginChallengeResponse.AllowCredential(
                        "public-key",
                        Base64UrlUtil.encodeToString(credential.getCredentialId()),
                        parseTransports(credential.getTransports())));
            }
        }
        return new BiometricDtos.WebAuthnLoginChallengeResponse(
                issued.challengeId().toString(),
                Base64UrlUtil.encodeToString(issued.challenge()),
                authProperties.getWebauthn().getRpId(),
                authProperties.getWebauthn().getChallengeTtlSeconds() * 1000L,
                "required",
                List.copyOf(allow),
                issued.expiresAt());
    }

    public AuthUserResponse webauthnVerify(
            BiometricDtos.WebAuthnLoginVerifyRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        UUID challengeId = parseUuid(request.challengeId());
        ConsumedChallenge consumed = challengeStore.consume(challengeId, ChallengeKind.WEBAUTHN_LOGIN);
        byte[] rawId = decodeRawId(request.rawId());
        ActorWebAuthnCredential credential = credentialRepository
                .findByCredentialId(rawId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.WEBAUTHN_CREDENTIAL_UNKNOWN,
                        "WebAuthn credential unknown",
                        HttpStatus.UNAUTHORIZED));
        consumed.expectedActorId().ifPresent(expected -> {
            if (!expected.equals(credential.getActorId())) {
                throw new AccessException(
                        AccessErrorCode.WEBAUTHN_CREDENTIAL_UNKNOWN,
                        "WebAuthn credential unknown",
                        HttpStatus.UNAUTHORIZED);
            }
        });
        VerifiedAssertion verified = assertionVerifier.verify(
                consumed.challenge(),
                request.response().clientDataJSON(),
                request.response().authenticatorData(),
                request.response().signature(),
                rawId,
                decodeOptional(request.response().userHandle()),
                credential.getUserHandle(),
                credential.getSignCount());
        assertionVerifier.verifySignature(credential.getPublicKeyCose(), verified);
        return transactionTemplate.execute(status -> {
            ActorLookup.ActorSummary actor = actorLookup
                    .findByActorId(credential.getActorId())
                    .orElseThrow(this::invalidCredentials);
            if (!actor.enabled()) {
                throw disabled();
            }
            Instant now = clock.instant();
            int updated = credentialRepository.advanceSignCountAtomically(
                    credential.getId(), verified.signCount(), now);
            if (updated != 1) {
                throw new AccessException(
                        AccessErrorCode.WEBAUTHN_SIGN_COUNT_REGRESSION,
                        "WebAuthn sign count must increase monotonically",
                        HttpStatus.CONFLICT);
            }
            return authService.mintSessionForVerifiedActor(
                    actor.actorId(), httpRequest, httpResponse, LoginMethod.WEBAUTHN);
        });
    }

    public BiometricDtos.FaceChallengeResponse faceChallenge(BiometricDtos.FaceChallengeRequest request) {
        if (!loginPolicy.faceEnabled()) {
            throw faceUnavailable();
        }
        String actorId = request.actorId().trim();
        ActorLookup.ActorSummary actor = actorLookup.findByActorId(actorId).orElseThrow(this::invalidCredentials);
        if (!actor.enabled()) {
            throw disabled();
        }
        if (!faceReferenceRepository.existsById(actorId)) {
            throw new AccessException(
                    AccessErrorCode.FACE_REFERENCE_MISSING,
                    "Face reference missing",
                    HttpStatus.FORBIDDEN);
        }
        IssuedChallenge issued =
                challengeStore.issue(ChallengeKind.FACE_LOGIN, Optional.of(actorId));
        return new BiometricDtos.FaceChallengeResponse(
                issued.challengeId().toString(), issued.expiresAt());
    }

    public AuthUserResponse faceVerify(
            UUID challengeId, byte[] probeImage, String contentType,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        if (!loginPolicy.faceEnabled()) {
            throw faceUnavailable();
        }
        ConsumedChallenge consumed = challengeStore.consume(challengeId, ChallengeKind.FACE_LOGIN);
        String actorId = consumed
                .expectedActorId()
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.FACE_CHALLENGE_MISMATCH,
                        "Face challenge mismatch",
                        HttpStatus.BAD_REQUEST));
        FaceReferenceSnapshot snapshot = transactionTemplate.execute(status -> loadFaceSnapshot(actorId));
        byte[] referenceBytes = objectStorage.getObjectBytes(snapshot.objectKey());
        double score = faceMatchClient.similarity(referenceBytes, probeImage, contentType);
        if (score < authProperties.getFace().getMatchThreshold()) {
            throw new AccessException(
                    AccessErrorCode.FACE_BELOW_THRESHOLD,
                    "Face match below threshold",
                    HttpStatus.UNAUTHORIZED);
        }
        return transactionTemplate.execute(status -> mintFaceSession(actorId, snapshot.objectKey(), httpRequest, httpResponse));
    }

    public BiometricDtos.EnrollInspectResponse enrollInspect(BiometricDtos.EnrollInspectRequest request) {
        return credentialService.inspectEnrollmentToken(request.enrollmentToken());
    }

    private AuthUserResponse mintFaceSession(
            String actorId, String expectedObjectKey, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        ActorLookup.ActorSummary actor = actorLookup.findByActorId(actorId).orElseThrow(this::invalidCredentials);
        if (!actor.enabled()) {
            throw disabled();
        }
        ActorFaceReference ref = faceReferenceRepository
                .findById(actorId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.FACE_REFERENCE_MISSING,
                        "Face reference missing",
                        HttpStatus.FORBIDDEN));
        if (!expectedObjectKey.equals(ref.getObjectKey())) {
            throw new AccessException(
                    AccessErrorCode.FACE_REFERENCE_MISSING,
                    "Face reference missing",
                    HttpStatus.FORBIDDEN);
        }
        return authService.mintSessionForVerifiedActor(actor.actorId(), httpRequest, httpResponse, LoginMethod.FACE);
    }

    private FaceReferenceSnapshot loadFaceSnapshot(String actorId) {
        ActorLookup.ActorSummary actor = actorLookup.findByActorId(actorId).orElseThrow(this::invalidCredentials);
        if (!actor.enabled()) {
            throw disabled();
        }
        ActorFaceReference ref = faceReferenceRepository
                .findById(actorId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.FACE_REFERENCE_MISSING,
                        "Face reference missing",
                        HttpStatus.FORBIDDEN));
        return new FaceReferenceSnapshot(ref.getObjectKey());
    }

    private record FaceReferenceSnapshot(String objectKey) {}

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

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (Exception ex) {
            throw new AccessException(
                    AccessErrorCode.VALIDATION_FAILED, "Invalid challengeId", HttpStatus.BAD_REQUEST);
        }
    }

    private static byte[] decodeRawId(String rawId) {
        try {
            return Base64UrlUtil.decode(rawId);
        } catch (Exception ex) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_ASSERTION_INVALID,
                    "WebAuthn assertion is invalid",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private static byte[] decodeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Base64UrlUtil.decode(value);
        } catch (Exception ex) {
            throw new AccessException(
                    AccessErrorCode.WEBAUTHN_ASSERTION_INVALID,
                    "WebAuthn assertion is invalid",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private AccessException invalidCredentials() {
        return new AccessException(
                AccessErrorCode.INVALID_CREDENTIALS, "Invalid username or password", HttpStatus.UNAUTHORIZED);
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
}
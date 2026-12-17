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
import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
import com.factory.central.access.biometric.domain.ChallengeKind;
import com.factory.central.access.biometric.persistence.ActorWebAuthnCredentialRepository;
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
public class BiometricFieldAuthService {

    private final ActorLookup actorLookup;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final BiometricChallengeStore challengeStore;
    private final WebAuthnAssertionVerifier assertionVerifier;
    private final AuthService authService;
    private final AuthProperties authProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BiometricFieldAuthService(
            ActorLookup actorLookup,
            ActorWebAuthnCredentialRepository credentialRepository,
            BiometricChallengeStore challengeStore,
            WebAuthnAssertionVerifier assertionVerifier,
            AuthService authService,
            AuthProperties authProperties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.actorLookup = actorLookup;
        this.credentialRepository = credentialRepository;
        this.challengeStore = challengeStore;
        this.assertionVerifier = assertionVerifier;
        this.authService = authService;
        this.authProperties = authProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public BiometricDtos.WebAuthnLoginChallengeResponse challenge(Optional<String> actorId) {
        if (actorId.isPresent()) {
            ActorLookup.ActorSummary actor = actorLookup
                    .findByActorId(actorId.get())
                    .orElseThrow(() -> new AccessException(
                            AccessErrorCode.INVALID_CREDENTIALS, "Actor not found", HttpStatus.NOT_FOUND));
            if (!actor.enabled()) {
                throw disabled();
            }
            if (credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).isEmpty()) {
                throw new AccessException(
                        AccessErrorCode.CREDENTIAL_NOT_FOUND,
                        "Field credential not found",
                        HttpStatus.NOT_FOUND);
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

    public AuthUserResponse verify(
            BiometricDtos.WebAuthnLoginVerifyRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        UUID challengeId = parseUuid(request.challengeId());
        ConsumedChallenge consumed = challengeStore.consume(challengeId, ChallengeKind.WEBAUTHN_LOGIN);
        byte[] rawId = decodeRawId(request.rawId());
        ActorWebAuthnCredential credential = credentialRepository
                .findByCredentialId(rawId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.CREDENTIAL_NOT_FOUND,
                        "Field credential not found",
                        HttpStatus.NOT_FOUND));
        consumed.expectedActorId().ifPresent(expected -> {
            if (!expected.equals(credential.getActorId())) {
                throw new AccessException(
                        AccessErrorCode.WEBAUTHN_ASSERTION_INVALID,
                        "WebAuthn assertion is invalid: actor mismatch",
                        HttpStatus.BAD_REQUEST);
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
                    .orElseThrow(() -> new AccessException(
                            AccessErrorCode.INVALID_CREDENTIALS, "Actor not found", HttpStatus.NOT_FOUND));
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

    private static AccessException disabled() {
        return new AccessException(AccessErrorCode.ACCOUNT_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
    }
}
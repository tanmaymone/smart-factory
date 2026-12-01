package com.factory.central.logbook.service;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.AuthService;
import com.factory.central.access.AuthUserResponse;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.auth.FieldAuthChallengeStore;
import com.factory.central.logbook.auth.FieldAuthChallengeStore.ConsumedChallenge;
import com.factory.central.logbook.auth.FieldAuthChallengeStore.IssuedChallenge;
import com.factory.central.logbook.auth.FieldFaceVerificationGateway;
import com.factory.central.logbook.auth.RoundStepUpTokenService;
import com.factory.central.logbook.domain.ActorWebAuthnCredential;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.ActorWebAuthnCredentialRepository;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeResponse;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyResponse;
import com.factory.central.logbook.webauthn.WebAuthnAssertionVerifier;
import com.factory.central.logbook.webauthn.WebAuthnAssertionVerifier.VerifiedAssertion;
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
public class FieldAuthService {

    private final ActorLookup actorLookup;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final FieldAuthChallengeStore challengeStore;
    private final WebAuthnAssertionVerifier assertionVerifier;
    private final FieldFaceVerificationGateway faceVerificationGateway;
    private final AuthService authService;
    private final RoundStepUpTokenService stepUpTokenService;
    private final LogbookProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public FieldAuthService(
            ActorLookup actorLookup,
            ActorWebAuthnCredentialRepository credentialRepository,
            FieldAuthChallengeStore challengeStore,
            WebAuthnAssertionVerifier assertionVerifier,
            FieldFaceVerificationGateway faceVerificationGateway,
            AuthService authService,
            RoundStepUpTokenService stepUpTokenService,
            LogbookProperties properties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.actorLookup = actorLookup;
        this.credentialRepository = credentialRepository;
        this.challengeStore = challengeStore;
        this.assertionVerifier = assertionVerifier;
        this.faceVerificationGateway = faceVerificationGateway;
        this.authService = authService;
        this.stepUpTokenService = stepUpTokenService;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public FieldAuthChallengeResponse challenge(FieldAuthChallengeRequest request) {
        Optional<String> actorId = Optional.ofNullable(request == null ? null : request.actorId())
                .map(String::trim)
                .filter(s -> !s.isEmpty());
        if (actorId.isPresent()) {
            ActorLookup.ActorSummary actor = actorLookup
                    .findByActorId(actorId.get())
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND));
            if (!actor.enabled()) {
                throw new LogbookException(
                        LogbookErrorCode.ACTOR_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
            }
            if (credentialRepository.findByActorIdOrderByCreatedAtDesc(actor.actorId()).isEmpty()) {
                throw new LogbookException(
                        LogbookErrorCode.CREDENTIAL_NOT_FOUND, "Field credential not found", HttpStatus.NOT_FOUND);
            }
        }
        IssuedChallenge issued = challengeStore.issue(actorId);
        List<FieldAuthChallengeResponse.AllowCredentialDescriptor> allow = new ArrayList<>();
        if (actorId.isPresent()) {
            for (ActorWebAuthnCredential credential :
                    credentialRepository.findByActorIdOrderByCreatedAtDesc(actorId.get())) {
                allow.add(new FieldAuthChallengeResponse.AllowCredentialDescriptor(
                        "public-key",
                        Base64UrlUtil.encodeToString(credential.getCredentialId()),
                        parseTransports(credential.getTransports())));
            }
        }
        return new FieldAuthChallengeResponse(
                issued.challengeId().toString(),
                Base64UrlUtil.encodeToString(issued.challenge()),
                properties.getWebauthn().getRpId(),
                properties.getWebauthn().getChallengeTtlSeconds() * 1000L,
                "required",
                List.copyOf(allow),
                issued.expiresAt());
    }

    public FieldAuthVerifyResponse verify(
            FieldAuthVerifyRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        UUID challengeId = parseUuid(request.challengeId(), "challengeId");
        ConsumedChallenge consumed = challengeStore.consume(challengeId);
        byte[] rawId = decodeRawId(request.rawId());
        ActorWebAuthnCredential credential = credentialRepository
                .findByCredentialId(rawId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.CREDENTIAL_NOT_FOUND, "Field credential not found", HttpStatus.NOT_FOUND));
        consumed.actorId().ifPresent(expected -> {
            if (!expected.equals(credential.getActorId())) {
                throw new LogbookException(
                        LogbookErrorCode.WEBAUTHN_ASSERTION_INVALID,
                        "WebAuthn assertion is invalid: actor mismatch",
                        HttpStatus.BAD_REQUEST);
            }
        });
        ActorLookup.ActorSummary actor = actorLookup
                .findByActorId(credential.getActorId())
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND));
        if (!actor.enabled()) {
            throw new LogbookException(
                    LogbookErrorCode.ACTOR_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
        }
        byte[] userHandle = decodeOptional(request.response().userHandle());
        VerifiedAssertion verified = assertionVerifier.verify(
                consumed.challenge(),
                request.response().clientDataJSON(),
                request.response().authenticatorData(),
                request.response().signature(),
                rawId,
                userHandle,
                credential.getUserHandle(),
                credential.getSignCount());
        assertionVerifier.verifySignature(credential.getPublicKeyCose(), verified);
        faceVerificationGateway.verifyIfConfigured(actor.actorId(), null);
        AuthUserResponse session = transactionTemplate.execute(status -> {
            ActorLookup.ActorSummary current = actorLookup
                    .findByActorId(actor.actorId())
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND));
            if (!current.enabled()) {
                throw new LogbookException(
                        LogbookErrorCode.ACTOR_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
            }
            Instant now = clock.instant();
            int updated = credentialRepository.advanceSignCountAtomically(
                    credential.getId(), verified.signCount(), now);
            if (updated != 1) {
                throw new LogbookException(
                        LogbookErrorCode.WEBAUTHN_SIGN_COUNT_REGRESSION,
                        "WebAuthn sign count must increase monotonically",
                        HttpStatus.CONFLICT);
            }
            try {
                return authService.mintSessionForVerifiedActor(current.actorId(), httpRequest, httpResponse);
            } catch (AccessException ex) {
                if (AccessErrorCode.ACCOUNT_DISABLED.equals(ex.getCode())) {
                    throw new LogbookException(
                            LogbookErrorCode.ACTOR_DISABLED, "Actor account is disabled", HttpStatus.FORBIDDEN);
                }
                if (AccessErrorCode.UNAUTHENTICATED.equals(ex.getCode())) {
                    throw new LogbookException(
                            LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND);
                }
                throw ex;
            }
        });
        Instant stepUpExpires = stepUpTokenService.writeStepUpCookie(session.actorId(), httpRequest, httpResponse);
        return new FieldAuthVerifyResponse(
                session.actorId(), session.displayName(), session.role(), stepUpExpires, null);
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

    private static UUID parseUuid(String raw, String field) {
        try {
            return UUID.fromString(raw.trim());
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter '" + field + "'",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private static byte[] decodeRawId(String rawId) {
        try {
            return Base64UrlUtil.decode(rawId);
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_ASSERTION_INVALID,
                    "WebAuthn assertion is invalid: malformed rawId",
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
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_ASSERTION_INVALID,
                    "WebAuthn assertion is invalid: malformed userHandle",
                    HttpStatus.BAD_REQUEST);
        }
    }
}
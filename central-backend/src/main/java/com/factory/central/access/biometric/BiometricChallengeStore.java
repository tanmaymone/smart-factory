package com.factory.central.access.biometric;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.AuthProperties;
import com.factory.central.access.biometric.domain.ChallengeKind;
import com.github.f4b6a3.uuid.UuidCreator;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BiometricChallengeStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, PendingChallenge> challenges = new ConcurrentHashMap<>();

    public BiometricChallengeStore(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public IssuedChallenge issue(ChallengeKind kind, Optional<String> expectedActorId) {
        pruneExpired();
        enforceCapacity();
        byte[] challenge = new byte[32];
        RANDOM.nextBytes(challenge);
        UUID challengeId = UuidCreator.getTimeOrderedEpoch();
        Instant expiresAt = clock.instant().plusSeconds(properties.getWebauthn().getChallengeTtlSeconds());
        challenges.put(
                challengeId,
                new PendingChallenge(
                        challenge,
                        kind,
                        expectedActorId.map(String::trim).filter(s -> !s.isEmpty()),
                        expiresAt));
        return new IssuedChallenge(challengeId, challenge, expiresAt);
    }

    public ConsumedChallenge consume(UUID challengeId, ChallengeKind expectedKind) {
        PendingChallenge pending = challenges.get(challengeId);
        if (pending == null) {
            throw missing(expectedKind);
        }
        if (!pending.kind.equals(expectedKind)) {
            throw mismatch(expectedKind);
        }
        Instant now = clock.instant();
        if (!pending.expiresAt.isAfter(now)) {
            challenges.remove(challengeId);
            throw expired(expectedKind);
        }
        if (!challenges.remove(challengeId, pending)) {
            throw replayed(expectedKind);
        }
        return new ConsumedChallenge(pending.challenge, pending.kind, pending.expectedActorId);
    }

    private void pruneExpired() {
        Instant now = clock.instant();
        for (Map.Entry<UUID, PendingChallenge> entry : challenges.entrySet()) {
            if (!entry.getValue().expiresAt.isAfter(now)) {
                challenges.remove(entry.getKey(), entry.getValue());
            }
        }
    }

    /** Visible for integration tests asserting fail-fast paths do not allocate challenge slots. */
    public int pendingChallengeCount() {
        return challenges.size();
    }

    private void enforceCapacity() {
        int max = properties.getWebauthn().getMaxPendingChallenges();
        if (challenges.size() < max) {
            return;
        }
        pruneExpired();
        while (challenges.size() >= max && !challenges.isEmpty()) {
            challenges.keySet().stream().findFirst().ifPresent(challenges::remove);
        }
    }

    private static AccessException missing(ChallengeKind kind) {
        return kind == ChallengeKind.FACE_LOGIN ? faceMissing() : webauthnMissing();
    }

    private static AccessException mismatch(ChallengeKind kind) {
        return kind == ChallengeKind.FACE_LOGIN ? faceMismatch() : webauthnMismatch();
    }

    private static AccessException expired(ChallengeKind kind) {
        return new AccessException(
                kind == ChallengeKind.FACE_LOGIN
                        ? AccessErrorCode.FACE_CHALLENGE_EXPIRED
                        : AccessErrorCode.WEBAUTHN_CHALLENGE_EXPIRED,
                "Challenge expired",
                HttpStatus.GONE);
    }

    private static AccessException replayed(ChallengeKind kind) {
        return new AccessException(
                kind == ChallengeKind.FACE_LOGIN
                        ? AccessErrorCode.FACE_CHALLENGE_REPLAYED
                        : AccessErrorCode.WEBAUTHN_CHALLENGE_REPLAYED,
                "Challenge already consumed",
                HttpStatus.CONFLICT);
    }

    private static AccessException webauthnMissing() {
        return new AccessException(
                AccessErrorCode.WEBAUTHN_CHALLENGE_MISSING,
                "Authentication challenge not found",
                HttpStatus.BAD_REQUEST);
    }

    private static AccessException webauthnMismatch() {
        return new AccessException(
                AccessErrorCode.WEBAUTHN_CHALLENGE_MISMATCH,
                "Challenge kind mismatch",
                HttpStatus.BAD_REQUEST);
    }

    private static AccessException faceMissing() {
        return new AccessException(
                AccessErrorCode.FACE_CHALLENGE_MISSING,
                "Face challenge not found",
                HttpStatus.BAD_REQUEST);
    }

    private static AccessException faceMismatch() {
        return new AccessException(
                AccessErrorCode.FACE_CHALLENGE_MISMATCH,
                "Face challenge kind mismatch",
                HttpStatus.BAD_REQUEST);
    }

    private record PendingChallenge(
            byte[] challenge, ChallengeKind kind, Optional<String> expectedActorId, Instant expiresAt) {}

    public record IssuedChallenge(UUID challengeId, byte[] challenge, Instant expiresAt) {}

    public record ConsumedChallenge(byte[] challenge, ChallengeKind kind, Optional<String> expectedActorId) {}
}
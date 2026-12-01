package com.factory.central.logbook.auth;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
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
public class FieldAuthChallengeStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final LogbookProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, PendingChallenge> challenges = new ConcurrentHashMap<>();

    public FieldAuthChallengeStore(LogbookProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public IssuedChallenge issue(Optional<String> actorId) {
        pruneExpired();
        enforceCapacity();
        byte[] challenge = new byte[32];
        RANDOM.nextBytes(challenge);
        UUID challengeId = UuidCreator.getTimeOrderedEpoch();
        Instant expiresAt = clock.instant().plusSeconds(properties.getWebauthn().getChallengeTtlSeconds());
        challenges.put(
                challengeId,
                new PendingChallenge(challenge, actorId.map(String::trim).filter(s -> !s.isEmpty()), expiresAt, false));
        return new IssuedChallenge(challengeId, challenge, expiresAt);
    }

    public ConsumedChallenge consume(UUID challengeId) {
        PendingChallenge pending = challenges.get(challengeId);
        if (pending == null) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_MISSING,
                    "Authentication challenge not found",
                    HttpStatus.BAD_REQUEST);
        }
        if (pending.consumed) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_REPLAYED,
                    "Authentication challenge already consumed",
                    HttpStatus.CONFLICT);
        }
        Instant now = clock.instant();
        if (!pending.expiresAt.isAfter(now)) {
            challenges.remove(challengeId);
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_EXPIRED,
                    "Authentication challenge expired",
                    HttpStatus.GONE);
        }
        if (!challenges.remove(challengeId, pending)) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_REPLAYED,
                    "Authentication challenge already consumed",
                    HttpStatus.CONFLICT);
        }
        return new ConsumedChallenge(pending.challenge, pending.actorId);
    }

    private void pruneExpired() {
        Instant now = clock.instant();
        for (Map.Entry<UUID, PendingChallenge> entry : challenges.entrySet()) {
            if (!entry.getValue().expiresAt.isAfter(now)) {
                challenges.remove(entry.getKey(), entry.getValue());
            }
        }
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

    private record PendingChallenge(byte[] challenge, Optional<String> actorId, Instant expiresAt, boolean consumed) {}

    public record IssuedChallenge(UUID challengeId, byte[] challenge, Instant expiresAt) {}

    public record ConsumedChallenge(byte[] challenge, Optional<String> actorId) {}
}
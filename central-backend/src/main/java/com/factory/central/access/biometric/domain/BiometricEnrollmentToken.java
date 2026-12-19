package com.factory.central.access.biometric.domain;

import java.time.Instant;
import java.util.UUID;

public class BiometricEnrollmentToken {

    private UUID id;

    private String actorId;

    private String tokenHash;

    private String tokenPrefix;

    private String issuedBy;

    private String purpose = EnrollmentPurpose.WEBAUTHN.name();

    private byte[] pendingChallenge;

    private byte[] pendingUserHandle;

    private Instant challengeExpiresAt;

    private Instant createdAt;

    private Instant expiresAt;

    private Instant consumedAt;

    private Instant revokedAt;

    protected BiometricEnrollmentToken() {}

    public BiometricEnrollmentToken(
            UUID id,
            String actorId,
            String tokenHash,
            String tokenPrefix,
            String issuedBy,
            String purpose,
            Instant createdAt,
            Instant expiresAt) {
        this.id = id;
        this.actorId = actorId;
        this.tokenHash = tokenHash;
        this.tokenPrefix = tokenPrefix;
        this.issuedBy = issuedBy;
        this.purpose = purpose == null ? EnrollmentPurpose.WEBAUTHN.name() : purpose;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public static BiometricEnrollmentToken loaded(
            UUID id,
            String actorId,
            String tokenHash,
            String tokenPrefix,
            String issuedBy,
            String purpose,
            byte[] pendingChallenge,
            byte[] pendingUserHandle,
            Instant challengeExpiresAt,
            Instant createdAt,
            Instant expiresAt,
            Instant consumedAt,
            Instant revokedAt) {
        BiometricEnrollmentToken token = new BiometricEnrollmentToken(
                id, actorId, tokenHash, tokenPrefix, issuedBy, purpose, createdAt, expiresAt);
        token.pendingChallenge = pendingChallenge;
        token.pendingUserHandle = pendingUserHandle;
        token.challengeExpiresAt = challengeExpiresAt;
        token.consumedAt = consumedAt;
        token.revokedAt = revokedAt;
        return token;
    }

    public UUID getId() {
        return id;
    }

    public String getActorId() {
        return actorId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getTokenPrefix() {
        return tokenPrefix;
    }

    public String getIssuedBy() {
        return issuedBy;
    }

    public String getPurpose() {
        return purpose;
    }

    public byte[] getPendingChallenge() {
        return pendingChallenge;
    }

    public void setPendingChallenge(byte[] pendingChallenge) {
        this.pendingChallenge = pendingChallenge;
    }

    public byte[] getPendingUserHandle() {
        return pendingUserHandle;
    }

    public void setPendingUserHandle(byte[] pendingUserHandle) {
        this.pendingUserHandle = pendingUserHandle;
    }

    public Instant getChallengeExpiresAt() {
        return challengeExpiresAt;
    }

    public void setChallengeExpiresAt(Instant challengeExpiresAt) {
        this.challengeExpiresAt = challengeExpiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(Instant consumedAt) {
        this.consumedAt = consumedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }
}

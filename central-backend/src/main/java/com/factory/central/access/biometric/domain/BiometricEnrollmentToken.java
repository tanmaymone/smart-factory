package com.factory.central.access.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_credential_enrollment_tokens")
public class BiometricEnrollmentToken {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "actor_id", length = 255, nullable = false)
    private String actorId;

    @Column(name = "token_hash", length = 64, nullable = false)
    private String tokenHash;

    @Column(name = "token_prefix", length = 32, nullable = false)
    private String tokenPrefix;

    @Column(name = "issued_by", length = 255, nullable = false)
    private String issuedBy;

    @Column(name = "purpose", length = 16, nullable = false)
    private String purpose = EnrollmentPurpose.WEBAUTHN.name();

    @Column(name = "pending_challenge")
    private byte[] pendingChallenge;

    @Column(name = "pending_user_handle")
    private byte[] pendingUserHandle;

    @Column(name = "challenge_expires_at")
    private Instant challengeExpiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "revoked_at")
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
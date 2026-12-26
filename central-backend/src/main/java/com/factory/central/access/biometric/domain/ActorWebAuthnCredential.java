package com.factory.central.access.biometric.domain;

import java.time.Instant;
import java.util.UUID;

public class ActorWebAuthnCredential {

    private UUID id;

    private String actorId;

    private byte[] userHandle;

    private byte[] credentialId;

    private byte[] publicKeyCose;

    private long signCount;

    private String transports;

    private String label;

    private Instant createdAt;

    private Instant lastUsedAt;

    protected ActorWebAuthnCredential() {}

    public ActorWebAuthnCredential(
            UUID id,
            String actorId,
            byte[] userHandle,
            byte[] credentialId,
            byte[] publicKeyCose,
            long signCount,
            String transports,
            String label,
            Instant createdAt) {
        this.id = id;
        this.actorId = actorId;
        this.userHandle = userHandle;
        this.credentialId = credentialId;
        this.publicKeyCose = publicKeyCose;
        this.signCount = signCount;
        this.transports = transports;
        this.label = label;
        this.createdAt = createdAt;
    }

    public static ActorWebAuthnCredential loaded(
            UUID id,
            String actorId,
            byte[] userHandle,
            byte[] credentialId,
            byte[] publicKeyCose,
            long signCount,
            String transports,
            String label,
            Instant createdAt,
            Instant lastUsedAt) {
        ActorWebAuthnCredential credential = new ActorWebAuthnCredential(
                id, actorId, userHandle, credentialId, publicKeyCose, signCount, transports, label, createdAt);
        credential.lastUsedAt = lastUsedAt;
        return credential;
    }

    public UUID getId() {
        return id;
    }

    public String getActorId() {
        return actorId;
    }

    public byte[] getUserHandle() {
        return userHandle;
    }

    public byte[] getCredentialId() {
        return credentialId;
    }

    public byte[] getPublicKeyCose() {
        return publicKeyCose;
    }

    public long getSignCount() {
        return signCount;
    }

    public String getTransports() {
        return transports;
    }

    public String getLabel() {
        return label;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }
}

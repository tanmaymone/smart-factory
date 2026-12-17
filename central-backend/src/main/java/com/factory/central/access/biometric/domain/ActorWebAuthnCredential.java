package com.factory.central.access.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "actor_webauthn_credentials")
public class ActorWebAuthnCredential {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "actor_id", length = 255, nullable = false)
    private String actorId;

    @Column(name = "user_handle", nullable = false)
    private byte[] userHandle;

    @Column(name = "credential_id", nullable = false)
    private byte[] credentialId;

    @Column(name = "public_key_cose", nullable = false)
    private byte[] publicKeyCose;

    @Column(name = "sign_count", nullable = false)
    private long signCount;

    @Column(name = "transports", length = 255)
    private String transports;

    @Column(name = "label", length = 128)
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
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
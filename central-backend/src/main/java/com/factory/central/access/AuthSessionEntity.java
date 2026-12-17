package com.factory.central.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "auth_sessions")
public class AuthSessionEntity {

    @Id
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "actor_id", nullable = false, length = 255)
    private String actorId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "login_method", nullable = false, length = 16)
    private String loginMethod = LoginMethod.PASSWORD.name();

    protected AuthSessionEntity() {}

    public AuthSessionEntity(String tokenHash, String actorId, Instant createdAt, Instant expiresAt) {
        this(tokenHash, actorId, createdAt, expiresAt, LoginMethod.PASSWORD.name());
    }

    public AuthSessionEntity(
            String tokenHash, String actorId, Instant createdAt, Instant expiresAt, String loginMethod) {
        this.tokenHash = tokenHash;
        this.actorId = actorId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.loginMethod = loginMethod == null ? LoginMethod.PASSWORD.name() : loginMethod;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getActorId() {
        return actorId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    public String getLoginMethod() {
        return loginMethod;
    }

    public void setLoginMethod(String loginMethod) {
        this.loginMethod = loginMethod;
    }
}
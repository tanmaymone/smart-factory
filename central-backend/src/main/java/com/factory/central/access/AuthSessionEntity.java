package com.factory.central.access;

import java.time.Instant;

public class AuthSessionEntity {

    private String tokenHash;

    private String actorId;

    private Instant createdAt;

    private Instant expiresAt;

    private Instant revokedAt;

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

    public static AuthSessionEntity loaded(
            String tokenHash,
            String actorId,
            Instant createdAt,
            Instant expiresAt,
            Instant revokedAt,
            String loginMethod) {
        AuthSessionEntity entity = new AuthSessionEntity(tokenHash, actorId, createdAt, expiresAt, loginMethod);
        entity.revokedAt = revokedAt;
        return entity;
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

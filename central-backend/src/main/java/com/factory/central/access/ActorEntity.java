package com.factory.central.access;

import java.time.Instant;

public class ActorEntity {

    private String actorId;

    private String displayName;

    private ActorRole role;

    private String passwordHash;

    private boolean enabled = true;

    private boolean bootstrap = false;

    private Instant createdAt;

    private Instant updatedAt;

    protected ActorEntity() {}

    public ActorEntity(String actorId, String displayName, ActorRole role) {
        this.actorId = actorId;
        this.displayName = displayName;
        this.role = role;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static ActorEntity loaded(
            String actorId,
            String displayName,
            ActorRole role,
            String passwordHash,
            boolean enabled,
            boolean bootstrap,
            Instant createdAt,
            Instant updatedAt) {
        ActorEntity entity = new ActorEntity();
        entity.actorId = actorId;
        entity.displayName = displayName;
        entity.role = role;
        entity.passwordHash = passwordHash;
        entity.enabled = enabled;
        entity.bootstrap = bootstrap;
        entity.createdAt = createdAt;
        entity.updatedAt = updatedAt;
        return entity;
    }

    public String getActorId() {
        return actorId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public ActorRole getRole() {
        return role;
    }

    public void setRole(ActorRole role) {
        this.role = role;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isBootstrap() {
        return bootstrap;
    }

    public void setBootstrap(boolean bootstrap) {
        this.bootstrap = bootstrap;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void touchUpdatedAt(Instant at) {
        this.updatedAt = at;
    }

    public ActorContext toContext() {
        return new ActorContext(actorId, displayName, role);
    }
}

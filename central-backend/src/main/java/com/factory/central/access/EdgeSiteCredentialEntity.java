package com.factory.central.access;

import java.time.Instant;
import java.util.UUID;

public class EdgeSiteCredentialEntity {

    private UUID id;

    private String siteId;

    private String label;

    private String tokenPrefix;

    private String tokenHash;

    private String createdBy;

    private Instant createdAt;

    private Instant revokedAt;

    protected EdgeSiteCredentialEntity() {}

    public EdgeSiteCredentialEntity(
            UUID id,
            String siteId,
            String label,
            String tokenPrefix,
            String tokenHash,
            String createdBy,
            Instant createdAt) {
        this.id = id;
        this.siteId = siteId;
        this.label = label;
        this.tokenPrefix = tokenPrefix;
        this.tokenHash = tokenHash;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public static EdgeSiteCredentialEntity loaded(
            UUID id,
            String siteId,
            String label,
            String tokenPrefix,
            String tokenHash,
            String createdBy,
            Instant createdAt,
            Instant revokedAt) {
        EdgeSiteCredentialEntity entity =
                new EdgeSiteCredentialEntity(id, siteId, label, tokenPrefix, tokenHash, createdBy, createdAt);
        entity.revokedAt = revokedAt;
        return entity;
    }

    public UUID getId() {
        return id;
    }

    public String getSiteId() {
        return siteId;
    }

    public String getLabel() {
        return label;
    }

    public String getTokenPrefix() {
        return tokenPrefix;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public boolean isActive() {
        return revokedAt == null;
    }
}

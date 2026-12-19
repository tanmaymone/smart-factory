package com.factory.central.access.biometric.domain;

import java.time.Instant;

public class ActorFaceReference {

    private String actorId;

    private String objectKey;

    private String contentType;

    private String sha256Hex;

    private String updatedBy;

    private Instant updatedAt;

    protected ActorFaceReference() {}

    public ActorFaceReference(
            String actorId,
            String objectKey,
            String contentType,
            String sha256Hex,
            String updatedBy,
            Instant updatedAt) {
        this.actorId = actorId;
        this.objectKey = objectKey;
        this.contentType = contentType;
        this.sha256Hex = sha256Hex;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
    }

    public String getActorId() {
        return actorId;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public String getContentType() {
        return contentType;
    }

    public String getSha256Hex() {
        return sha256Hex;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

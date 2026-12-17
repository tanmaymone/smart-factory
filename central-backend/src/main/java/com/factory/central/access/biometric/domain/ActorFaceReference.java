package com.factory.central.access.biometric.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "actor_face_reference")
public class ActorFaceReference {

    @Id
    @Column(name = "actor_id", length = 255, nullable = false)
    private String actorId;

    @Column(name = "object_key", length = 512, nullable = false)
    private String objectKey;

    @Column(name = "content_type", length = 64, nullable = false)
    private String contentType;

    @Column(name = "sha256_hex", length = 64, nullable = false)
    private String sha256Hex;

    @Column(name = "updated_by", length = 255, nullable = false)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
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
package com.factory.central.logbook.domain;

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

    public String getActorId() {
        return actorId;
    }
}
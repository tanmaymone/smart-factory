package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActorWebAuthnCredentialRepository extends JpaRepository<ActorWebAuthnCredential, UUID> {

    List<ActorWebAuthnCredential> findByActorIdOrderByCreatedAtDesc(String actorId);

    Optional<ActorWebAuthnCredential> findByActorIdAndId(String actorId, UUID id);

    boolean existsByCredentialId(byte[] credentialId);

    Optional<ActorWebAuthnCredential> findByCredentialId(byte[] credentialId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            """
            UPDATE ActorWebAuthnCredential c
               SET c.signCount = :newSignCount,
                   c.lastUsedAt = :usedAt
             WHERE c.id = :id
               AND ((c.signCount = 0 AND :newSignCount >= 0) OR :newSignCount > c.signCount)
            """)
    int advanceSignCountAtomically(
            @Param("id") UUID id, @Param("newSignCount") long newSignCount, @Param("usedAt") Instant usedAt);
}
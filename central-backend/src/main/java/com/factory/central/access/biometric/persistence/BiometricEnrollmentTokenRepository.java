package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.BiometricEnrollmentToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BiometricEnrollmentTokenRepository extends JpaRepository<BiometricEnrollmentToken, UUID> {

    Optional<BiometricEnrollmentToken> findByTokenHash(String tokenHash);

    @Query(
            """
            SELECT t FROM BiometricEnrollmentToken t
            WHERE t.actorId = :actorId
              AND t.consumedAt IS NULL
              AND t.revokedAt IS NULL
              AND t.expiresAt > :now
            ORDER BY t.createdAt DESC
            """)
    List<BiometricEnrollmentToken> findActiveByActorId(@Param("actorId") String actorId, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE BiometricEnrollmentToken t
            SET t.consumedAt = :now
            WHERE t.id = :id
              AND t.consumedAt IS NULL
              AND t.revokedAt IS NULL
              AND t.expiresAt > :now
              AND t.challengeExpiresAt > :now
            """)
    int consumePendingToken(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE BiometricEnrollmentToken t
            SET t.consumedAt = :now
            WHERE t.id = :id
              AND t.consumedAt IS NULL
              AND t.revokedAt IS NULL
              AND t.expiresAt > :now
              AND t.purpose = :purpose
            """)
    int consumeTokenCas(@Param("id") UUID id, @Param("now") Instant now, @Param("purpose") String purpose);
}
package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookCredentialEnrollmentToken;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LogbookCredentialEnrollmentTokenRepository
        extends JpaRepository<LogbookCredentialEnrollmentToken, UUID> {

    Optional<LogbookCredentialEnrollmentToken> findByTokenHash(String tokenHash);

    @Query(
            """
            SELECT t FROM LogbookCredentialEnrollmentToken t
            WHERE t.actorId = :actorId
              AND t.consumedAt IS NULL
              AND t.expiresAt > :now
            ORDER BY t.createdAt DESC
            """)
    List<LogbookCredentialEnrollmentToken> findActiveByActorId(
            @Param("actorId") String actorId, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE LogbookCredentialEnrollmentToken t
            SET t.consumedAt = :now
            WHERE t.id = :id
              AND t.consumedAt IS NULL
              AND t.expiresAt > :now
              AND t.challengeExpiresAt > :now
            """)
    int consumePendingToken(@Param("id") UUID id, @Param("now") Instant now);
}
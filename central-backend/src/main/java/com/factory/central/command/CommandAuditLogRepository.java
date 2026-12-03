package com.factory.central.command;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommandAuditLogRepository extends JpaRepository<CommandAuditLog, UUID> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE command_audit_logs
                    SET status = :status,
                        applied_value = :appliedValue,
                        rejection_reason = :rejectionReason,
                        acked_at = :ackedAt
                    WHERE command_id = :commandId
                      AND status = 'VALIDATED_DISPATCHED'
                    """,
            nativeQuery = true)
    int transitionFromDispatched(
            @Param("commandId") UUID commandId,
            @Param("status") String status,
            @Param("appliedValue") String appliedValue,
            @Param("rejectionReason") String rejectionReason,
            @Param("ackedAt") Instant ackedAt);

    Optional<CommandAuditLog> findByCommandId(UUID commandId);

    @Query("""
            SELECT c FROM CommandAuditLog c
            WHERE (:siteId IS NULL OR c.siteId = :siteId)
              AND (:lineId IS NULL OR c.lineId = :lineId)
              AND (:tagCode IS NULL OR c.tagCode = :tagCode)
              AND (:status IS NULL OR c.status = :status)
              AND (:requestedByPattern IS NULL OR LOWER(c.requestedBy) LIKE :requestedByPattern)
              AND c.createdAt >= :createdFrom
              AND c.createdAt <= :createdTo
            ORDER BY c.createdAt DESC
            """)
    List<CommandAuditLog> findFiltered(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("tagCode") String tagCode,
            @Param("status") CommandStatus status,
            @Param("requestedByPattern") String requestedByPattern,
            @Param("createdFrom") Instant createdFrom,
            @Param("createdTo") Instant createdTo,
            Pageable pageable);

    @Query("""
            SELECT COUNT(c) FROM CommandAuditLog c
            WHERE (:siteId IS NULL OR c.siteId = :siteId)
              AND (:lineId IS NULL OR c.lineId = :lineId)
              AND (:tagCode IS NULL OR c.tagCode = :tagCode)
              AND (:status IS NULL OR c.status = :status)
              AND (:requestedByPattern IS NULL OR LOWER(c.requestedBy) LIKE :requestedByPattern)
              AND c.createdAt >= :createdFrom
              AND c.createdAt <= :createdTo
            """)
    long countFiltered(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("tagCode") String tagCode,
            @Param("status") CommandStatus status,
            @Param("requestedByPattern") String requestedByPattern,
            @Param("createdFrom") Instant createdFrom,
            @Param("createdTo") Instant createdTo);

    @Query("""
            SELECT c FROM CommandAuditLog c
            WHERE c.status = com.factory.central.command.CommandStatus.VALIDATED_DISPATCHED
              AND c.createdAt <= :cutoff
            ORDER BY c.createdAt ASC
            """)
    List<CommandAuditLog> findExpiredDispatched(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Query("""
            SELECT c FROM CommandAuditLog c
            WHERE c.siteId = :siteId
              AND (:lineId IS NULL OR c.lineId = :lineId)
              AND c.createdAt >= :from
              AND c.createdAt <= :to
            ORDER BY c.createdAt DESC, c.commandId DESC
            """)
    List<CommandAuditLog> findForTimeline(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable);

    @Query("""
            SELECT COUNT(c) FROM CommandAuditLog c
            WHERE c.siteId = :siteId
              AND (:lineId IS NULL OR c.lineId = :lineId)
              AND c.createdAt >= :from
              AND c.createdAt <= :to
            """)
    long countForTimeline(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("from") Instant from,
            @Param("to") Instant to);
}

package com.factory.central.command;

import java.time.Instant;
import java.util.Collection;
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
            SELECT c FROM CommandAuditLog c WHERE c.commandId IN :commandIds
            """)
    List<CommandAuditLog> findByCommandIdIn(@Param("commandIds") Collection<UUID> commandIds);

    @Query("""
            SELECT DISTINCT c.recipeRuleId FROM CommandAuditLog c
            WHERE c.recipeRuleId IN :recipeRuleIds
              AND c.status = com.factory.central.command.CommandStatus.ACKED
              AND c.originType IN :originTypes
            """)
    List<UUID> findAckedRecipeRuleIdsAmong(
            @Param("recipeRuleIds") Collection<UUID> recipeRuleIds,
            @Param("originTypes") Collection<CommandOriginType> originTypes);

    @Query("""
            SELECT c FROM CommandAuditLog c
            WHERE (:siteId IS NULL OR c.siteId = :siteId)
              AND (:lineId IS NULL OR c.lineId = :lineId)
              AND (:tagCode IS NULL OR c.tagCode = :tagCode)
              AND (:status IS NULL OR c.status = :status)
              AND (:originType IS NULL OR c.originType = :originType)
              AND (:batchRunId IS NULL OR c.batchRunId = :batchRunId)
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
            @Param("originType") CommandOriginType originType,
            @Param("batchRunId") UUID batchRunId,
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
              AND (:originType IS NULL OR c.originType = :originType)
              AND (:batchRunId IS NULL OR c.batchRunId = :batchRunId)
              AND (:requestedByPattern IS NULL OR LOWER(c.requestedBy) LIKE :requestedByPattern)
              AND c.createdAt >= :createdFrom
              AND c.createdAt <= :createdTo
            """)
    long countFiltered(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("tagCode") String tagCode,
            @Param("status") CommandStatus status,
            @Param("originType") CommandOriginType originType,
            @Param("batchRunId") UUID batchRunId,
            @Param("requestedByPattern") String requestedByPattern,
            @Param("createdFrom") Instant createdFrom,
            @Param("createdTo") Instant createdTo);

    @Query("""
            SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM CommandAuditLog c
            WHERE c.siteId = :siteId AND c.lineId = :lineId AND c.tagCode = :tagCode
              AND c.status = com.factory.central.command.CommandStatus.VALIDATED_DISPATCHED
            """)
    boolean hasInFlightCommand(
            @Param("siteId") String siteId, @Param("lineId") String lineId, @Param("tagCode") String tagCode);

    @Query("""
            SELECT COUNT(c) FROM CommandAuditLog c
            WHERE c.batchRunId = :batchRunId AND c.recipeRuleId = :recipeRuleId
              AND c.originType = com.factory.central.command.CommandOriginType.RECIPE_AUTO
              AND c.createdAt >= :since
            """)
    long countRecipeAutoSince(
            @Param("batchRunId") UUID batchRunId,
            @Param("recipeRuleId") UUID recipeRuleId,
            @Param("since") Instant since);

    @Query("""
            SELECT COUNT(c) FROM CommandAuditLog c
            WHERE c.batchRunId = :batchRunId AND c.recipeRuleId = :recipeRuleId
              AND c.originType = com.factory.central.command.CommandOriginType.RECIPE_AUTO
            """)
    long countRecipeAutoInBatch(@Param("batchRunId") UUID batchRunId, @Param("recipeRuleId") UUID recipeRuleId);

    @Query("""
            SELECT c FROM CommandAuditLog c
            WHERE c.batchRunId = :batchRunId
              AND c.originType = com.factory.central.command.CommandOriginType.RECIPE_AUTO
              AND c.createdAt >= :since
              AND c.status IN (
                com.factory.central.command.CommandStatus.ACKED,
                com.factory.central.command.CommandStatus.REJECTED_VALIDATION,
                com.factory.central.command.CommandStatus.REJECTED_INTERLOCK,
                com.factory.central.command.CommandStatus.FAILED_EDGE,
                com.factory.central.command.CommandStatus.TIMEOUT)
            ORDER BY c.createdAt DESC
            """)
    List<CommandAuditLog> findRecipeAutoTerminalSince(
            @Param("batchRunId") UUID batchRunId, @Param("since") Instant since, Pageable pageable);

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

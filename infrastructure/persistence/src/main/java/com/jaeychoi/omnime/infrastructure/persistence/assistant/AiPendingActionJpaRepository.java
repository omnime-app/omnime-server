package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;

interface AiPendingActionJpaRepository extends JpaRepository<AiPendingActionEntity, UUID> {

    Optional<AiPendingActionEntity> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("DELETE FROM AiPendingActionEntity a WHERE a.createdAt < :before")
    int deleteCreatedBefore(@Param("before") Instant before);

    List<AiPendingActionEntity> findByUserIdAndRequestIdInOrderByCreatedAtAsc(UUID userId, Collection<UUID> requestIds);

    List<AiPendingActionEntity> findByUserIdAndStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
            UUID userId, PendingAction.Status status, Instant since);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AiPendingActionEntity a SET a.status = :to, a.decidedAt = :at
            WHERE a.id = :id AND a.userId = :userId AND a.status = :from AND a.createdAt >= :since
            """)
    int move(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("from") PendingAction.Status from,
            @Param("to") PendingAction.Status to,
            @Param("since") Instant since,
            @Param("at") Instant at);

    List<AiPendingActionEntity> findByUserIdAndClosedByRequestIdInOrderByCreatedAtAsc(
            UUID userId, Collection<UUID> requestIds);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AiPendingActionEntity a
            SET a.status = com.jaeychoi.omnime.domain.assistant.action.PendingAction.Status.DECLINED, a.decidedAt = :at,
                a.closedReason = :reason, a.closedByRequestId = :byRequest, a.closedMessage = :message
            WHERE a.id = :id AND a.userId = :userId AND a.status = :from
            """)
    int close(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("from") PendingAction.Status from,
            @Param("reason") PendingAction.Closure.Reason reason,
            @Param("byRequest") UUID byRequest,
            @Param("message") String message,
            @Param("at") Instant at);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AiPendingActionEntity a SET a.undoneAt = :at
            WHERE a.id = :id AND a.userId = :userId AND a.autoApplied = true AND a.undoneAt IS NULL
              AND a.status = com.jaeychoi.omnime.domain.assistant.action.PendingAction.Status.DONE
            """)
    int markUndone(@Param("id") UUID id, @Param("userId") UUID userId, @Param("at") Instant at);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AiPendingActionEntity a SET a.undoneAt = NULL
            WHERE a.id = :id AND a.userId = :userId AND a.autoApplied = true
            """)
    int clearUndone(@Param("id") UUID id, @Param("userId") UUID userId);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AiPendingActionEntity a SET a.status = :status, a.decidedAt = :at, a.resultEnc = :result
            WHERE a.id = :id AND a.userId = :userId AND a.status = com.jaeychoi.omnime.domain.assistant.action.PendingAction.Status.RUNNING
            """)
    int finish(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("status") PendingAction.Status status,
            @Param("result") SealedText result,
            @Param("at") Instant at);
}

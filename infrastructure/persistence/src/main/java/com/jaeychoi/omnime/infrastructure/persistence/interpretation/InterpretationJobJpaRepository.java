package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * 상태 전이는 전부 조건부 UPDATE다. 읽고 나서 쓰면 워커가 둘일 때 같은 잡을 둘 다 가져간다 —
 * 판정은 애플리케이션이 아니라 DB가 한다.
 *
 * <p>{@code @Transactional}이 각 메서드에 붙는 이유는 {@code @Modifying} 질의가 트랜잭션을 요구하기
 * 때문이다. 워커에는 감싸는 트랜잭션이 없다.
 */
interface InterpretationJobJpaRepository extends JpaRepository<InterpretationJobEntity, UUID> {

    Optional<InterpretationJobEntity> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 선점. {@code PENDING}일 때만 성공하므로 0행이면 남이 가져간 것이다. 시도 횟수를 같은 문장에서
     * 올려야 두 워커가 한 번씩 세지 않는다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = 'RUNNING', j.startedAt = :startedAt, j.attempts = j.attempts + 1
             WHERE j.id = :id AND j.status = 'PENDING'
            """)
    int claim(@Param("id") UUID id, @Param("startedAt") OffsetDateTime startedAt);

    /** 실패한 잡을 다시 대기로 되돌린다. 이미 끝난 잡은 건드리지 않는다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = 'PENDING', j.lastError = :lastError
             WHERE j.id = :id AND j.status = 'RUNNING'
            """)
    int release(@Param("id") UUID id, @Param("lastError") String lastError);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = :status,
                   j.interpretationId = :interpretationId,
                   j.lastError = :lastError,
                   j.finishedAt = :finishedAt
             WHERE j.id = :id AND j.status = 'RUNNING'
            """)
    int finish(
            @Param("id") UUID id,
            @Param("status") String status,
            @Param("interpretationId") UUID interpretationId,
            @Param("lastError") String lastError,
            @Param("finishedAt") OffsetDateTime finishedAt);

    List<InterpretationJobEntity> findByUserIdAndInterpretationIdIn(UUID userId, Collection<UUID> interpretationIds);

    /** 기록: 사용자가 직접 넣은 요청. 결과와 무관하게 전부다. */
    List<InterpretationJobEntity> findByUserIdAndInputSourceInOrderByCreatedAtDesc(
            UUID userId, Collection<String> inputSources, Pageable page);

    /** 기록: 메신저에서 자동으로 읽은 요청 중 일정을 찾은 것. 잡담은 여기서 걸린다. */
    List<InterpretationJobEntity> findByUserIdAndInputSourceNotInAndStatusOrderByCreatedAtDesc(
            UUID userId, Collection<String> inputSources, String status, Pageable page);

    @Query(
            """
            SELECT j.id FROM InterpretationJobEntity j
             WHERE j.status = 'PENDING' AND j.createdAt < :createdBefore
             ORDER BY j.createdAt
            """)
    List<UUID> findStalePending(@Param("createdBefore") OffsetDateTime createdBefore, Pageable page);

    @Query(
            """
            SELECT j.id FROM InterpretationJobEntity j
             WHERE j.status = 'RUNNING' AND j.startedAt < :startedBefore
             ORDER BY j.startedAt
            """)
    List<UUID> findStaleRunning(@Param("startedBefore") OffsetDateTime startedBefore, Pageable page);

    /**
     * 되살리기만 있고 고정이 없으면 죽은 워커가 남긴 잡이 큐와 DB 사이를 영원히 오간다.
     *
     * <p>{@code last_error}는 덮어쓰지 않는다 — 마지막 실패 사유가 "한도 초과"라는 사실보다 원인
     * 자체가 남아 있어야 한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = 'FAILED', j.finishedAt = :finishedAt
             WHERE j.status IN ('PENDING', 'RUNNING') AND j.attempts >= :maxAttempts
            """)
    int failExhausted(@Param("maxAttempts") int maxAttempts, @Param("finishedAt") OffsetDateTime finishedAt);
}

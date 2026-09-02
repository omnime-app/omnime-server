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
                   j.failureReason = :failureReason,
                   j.finishedAt = :finishedAt
             WHERE j.id = :id AND j.status = 'RUNNING'
            """)
    int finish(
            @Param("id") UUID id,
            @Param("status") String status,
            @Param("interpretationId") UUID interpretationId,
            @Param("lastError") String lastError,
            @Param("failureReason") String failureReason,
            @Param("finishedAt") OffsetDateTime finishedAt);

    List<InterpretationJobEntity> findByUserIdAndInterpretationIdIn(UUID userId, Collection<UUID> interpretationIds);

    /**
     * 이미 재시도한 잡. <b>빈손으로 끝난 재시도는 세지 않는다.</b>
     *
     * <p>결과를 못 낸 재시도가 한 번뿐인 기회를 태우면, 사용자는 아무것도 얻지 못한 채 다시 시도할
     * 길만 잃는다. 힌트를 새로 적는 것은 새 입력이므로 다시 물어볼 수 있어야 한다. 아직 도는 중인
     * 재시도(PENDING/RUNNING)는 센다 — 같은 잡을 두 번 실어 보내지 않기 위해서다.
     */
    @Query(
            """
            SELECT j.retriedFromJobId FROM InterpretationJobEntity j
             WHERE j.userId = :userId AND j.retriedFromJobId IN :jobIds
               AND j.status NOT IN ('NO_SCHEDULE', 'FAILED')
            """)
    List<UUID> findAlreadyRetried(@Param("userId") UUID userId, @Param("jobIds") Collection<UUID> jobIds);

    /**
     * 기록 한 페이지. 직접 넣은 요청은 결과와 무관하게, 그 밖의 출처는 그 상태인 것만 나온다.
     *
     * <p>{@code :afterId}가 {@code null}이면 첫 페이지다. uuid 비교는 PostgreSQL에서 바이트 단위
     * 무부호라 UUIDv7의 시간순과 같다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.userId = :userId
               AND (j.inputSource IN :directSources OR j.status = :statusForOthers)
               AND (:afterId IS NULL OR j.id < :afterId)
             ORDER BY j.id DESC
            """)
    List<InterpretationJobEntity> findHistoryPage(
            @Param("userId") UUID userId,
            @Param("directSources") Collection<String> directSources,
            @Param("statusForOthers") String statusForOthers,
            @Param("afterId") UUID afterId,
            Pageable page);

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
     * <p>고칠 대상을 <b>먼저 읽는 이유는 알려야 하기 때문이다</b> — 상태만 바꾸고 끝내면 화면은
     * "분석 중"에 멈춘다. 벌크 UPDATE는 바뀐 행을 돌려주지 못하므로 조회와 갱신을 나눈다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.status IN ('PENDING', 'RUNNING') AND j.attempts >= :maxAttempts
             ORDER BY j.createdAt
            """)
    List<InterpretationJobEntity> findExhausted(@Param("maxAttempts") int maxAttempts, Pageable page);

    /**
     * <b>기다린 지</b> 오래됐는데 아직 끝나지 않은 잡. 한 건에 허용한 시간을 넘긴 것들이다.
     *
     * <p>기준이 만든 때가 아니라 큐에 들어간 때인 이유는 보류 때문이다. 8월에 붙잡힌 요청을 9월에
     * 풀면 만든 때는 그대로 8월이라, 그것으로 재면 큐에 들어가는 순간 이미 예산을 넘긴 것으로 보여
     * 다음 스윕이 곧바로 실패시킨다 — 사용자는 한도 한 칸을 쓰고 아무것도 받지 못한다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.status IN ('PENDING', 'RUNNING') AND j.queuedAt < :queuedBefore
             ORDER BY j.queuedAt
            """)
    List<InterpretationJobEntity> findExpired(@Param("queuedBefore") OffsetDateTime queuedBefore, Pageable page);

    /**
     * 더 돌릴 수 없는 잡을 고정한다. {@code last_error}는 <b>이미 값이 있으면 덮어쓰지 않는다</b> —
     * 마지막 실패 사유가 "한도 초과"라는 사실보다 원인 자체가 남아 있어야 한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = 'FAILED',
                   j.failureReason = :failureReason,
                   j.lastError = COALESCE(j.lastError, :lastError),
                   j.finishedAt = :finishedAt
             WHERE j.id IN :ids AND j.status IN ('PENDING', 'RUNNING')
            """)
    int failAll(
            @Param("ids") Collection<UUID> ids,
            @Param("failureReason") String failureReason,
            @Param("lastError") String lastError,
            @Param("finishedAt") OffsetDateTime finishedAt);

    /**
     * 한도를 깎은 잡을 센다. <b>기준은 만든 때가 아니라 깎은 때다</b> — 붙잡아 둔 요청은 보관함에서
     * 푸는 날 비로소 그날의 한도를 깎으므로, 만든 때로 세면 다음 달에 푼 것이 지난달 자리에 앉는다.
     *
     * <p>어떤 잡이 깎는지는 {@code charged_at}이 있는지가 곧 답이다 — 연동에서 흘러들어온 것과 아직
     * 붙잡혀 있는 것은 비어 있다. 여기서 출처 목록을 다시 따지지 않으므로, 모달리티가 늘어날 때
     * 세는 자리를 함께 고치는 일이 없다.
     *
     * <p><b>양쪽 끝이 다 있다.</b> 아래쪽만 두면 이미 닫힌 구간이 그 뒤에 깎인 것까지 센다. 지금은
     * 구간이 늘 "지금"에서 나와 그런 일이 없지만, 구독 구간은 계산이 아니라 영수증이 준 만료 시각을
     * 읽어서 삼으므로 갱신이 늦게 닿는 동안 {@code resetsAt}이 과거일 수 있다 — 그때 위쪽 끝이 없으면
     * 방금 결제한 사용자가 지난 주기의 사용량에 막힌다.
     *
     * <p>상태를 가리지 않는다. 실패한 해석도 모델을 부른 뒤에 실패하므로 비용은 이미 나갔다.
     */
    @Query(
            value =
                    """
                    SELECT count(*) FROM interpretation_jobs
                    WHERE user_id = :userId
                      AND charged_at >= :startsAt
                      AND charged_at < :resetsAt
                    """,
            nativeQuery = true)
    long countCharged(
            @Param("userId") UUID userId,
            @Param("startsAt") OffsetDateTime startsAt,
            @Param("resetsAt") OffsetDateTime resetsAt);

    /**
     * 붙잡아 둔 요청 한 페이지. 새것부터, id 커서로 자른다.
     *
     * <p>id가 UUIDv7이라 값 자체가 시간순이고 유일하다 — 만든 때로 자르면 같은 순간에 들어온 둘이
     * 페이지 경계에서 하나씩 사라지거나 두 번 나온다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.userId = :userId AND j.status = 'HELD'
               AND (:afterId IS NULL OR j.id < :afterId)
             ORDER BY j.id DESC
            """)
    List<InterpretationJobEntity> findHeldPage(
            @Param("userId") UUID userId, @Param("afterId") UUID afterId, Pageable page);

    /**
     * 붙잡아 둔 요청 수.
     *
     * <p><b>상태를 파생 질의로 받지 않는다.</b> {@code status} 컬럼은 문자열이라 열거값을 그대로
     * 넘기면 Hibernate가 변환하지 못하고 요청 시점에 터진다 — 컴파일도 통과하고 도메인 테스트도
     * 통과한다. 목록 질의와 같은 방식으로 적어 두 곳이 같은 값을 본다.
     */
    @Query("SELECT count(j) FROM InterpretationJobEntity j WHERE j.userId = :userId AND j.status = 'HELD'")
    long countHeld(@Param("userId") UUID userId);
}

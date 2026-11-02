package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.math.BigDecimal;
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

    /**
     * 사진에서 다 만들지 못한 데의 기준을 적는다 — 실행 중인 잡만. 엔티티가 이 칸을 쓰지 않으므로(저장이 덮지 않게) 바로 고친다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    "UPDATE interpretation_jobs SET continue_after = :continueAfter WHERE id = :id AND status = 'RUNNING'",
            nativeQuery = true)
    int recordContinueAfter(@Param("id") UUID id, @Param("continueAfter") OffsetDateTime continueAfter);

    /** 이 요청을 이은 요청 — 실패로 끝난 것은 자리를 비운다(유일 색인의 조건과 같다). */
    @Query(
            """
            SELECT COUNT(j) > 0 FROM InterpretationJobEntity j
             WHERE j.continuesRequestId = :requestId AND j.status <> 'FAILED'
            """)
    boolean existsContinuation(@Param("requestId") UUID requestId);

    @Query(
            """
            SELECT j.continuesRequestId FROM InterpretationJobEntity j
             WHERE j.userId = :userId AND j.continuesRequestId IN :jobIds AND j.status <> 'FAILED'
            """)
    List<UUID> findContinued(@Param("userId") UUID userId, @Param("jobIds") Collection<UUID> jobIds);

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
     * 모임 방 턴 한 페이지 — 그 모임들의 연동 방에서 온 요청 중 모임 제안을 낸 것(첫 제안 id가 찬 것). 차단 사이인 연동한 사람은
     * 뺀다({@code :hiddenOwners}는 비지 않게 부르는 쪽이 자리표시를 넣는다). 다시 보내기는 들지 않는다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.teamId IN :teamIds
               AND j.createdAt >= :since
               AND j.sourceConnectionId IS NOT NULL
               AND j.retriedFromJobId IS NULL
               AND j.interpretationId IS NOT NULL
               AND j.userId NOT IN :hiddenOwners
               AND (:afterId IS NULL OR j.id < :afterId)
             ORDER BY j.id DESC
            """)
    List<InterpretationJobEntity> findTeamRoomPage(
            @Param("teamIds") Collection<UUID> teamIds,
            @Param("hiddenOwners") Collection<UUID> hiddenOwners,
            @Param("since") OffsetDateTime since,
            @Param("afterId") UUID afterId,
            Pageable page);

    /**
     * AI 대화 한 페이지 — {@code since} 이후에 만든 대화 턴, 새것부터. <b>턴의 조건은 {@code InterpretationJob#inConversation}과
     * 같다</b> — 다시 보낸 것이 아니고, 메신저 메시지에서 온 것이 아니고, 분석이거나 앱 안에서 보낸 해석(옛 행은 목적이 비어
     * 있다)이다.
     *
     * <p>앞의 두 조건을 맨 바깥에 둔 것은 {@code idx_interpretation_jobs_conversation}의 부분 조건과 같게 하려는 것이다 — 그래야
     * 계획기가 그 인덱스로 이 사람의 오늘 행만 짚는다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.userId = :userId
               AND j.createdAt >= :since
               AND j.sourceConnectionId IS NULL
               AND j.retriedFromJobId IS NULL
               AND (j.purpose = 'ANALYZE'
                    OR ((j.purpose IS NULL OR j.purpose = 'INTERPRET') AND j.inputSource IN :inAppSources))
               AND (:afterId IS NULL OR j.id < :afterId)
             ORDER BY j.id DESC
            """)
    List<InterpretationJobEntity> findConversationPage(
            @Param("userId") UUID userId,
            @Param("since") OffsetDateTime since,
            @Param("inAppSources") Collection<String> inAppSources,
            @Param("afterId") UUID afterId,
            Pageable page);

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

    /**
     * 큐에서 유실된 것으로 보이는 잡. <b>기준은 만든 때가 아니라 큐에 들어간 때다</b> -- 보관함에서
     * 방금 푼 요청은 만든 때가 지난달 그대로라, 그것으로 재면 풀자마자 유실로 보여 스윕이 매 회차
     * 다시 싣는다. 만료 조회가 같은 이유로 먼저 옮겨졌는데({@code V20260903_0500}) 이쪽이 함께
     * 가지 않았다.
     *
     * <p>보류는 {@code queued_at}이 비어 있어 비교가 참이 되지 않는다 -- 상태 목록에 기대지 않고도
     * 건드리지 않는다.
     */
    @Query(
            """
            SELECT j.id FROM InterpretationJobEntity j
             WHERE j.status = 'PENDING' AND j.queuedAt < :queuedBefore
             ORDER BY j.queuedAt
            """)
    List<UUID> findStalePending(@Param("queuedBefore") OffsetDateTime queuedBefore, Pageable page);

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
     *
     * <p><b>{@code PENDING}만 본다.</b> 예전에는 {@code RUNNING}도 함께 봤는데, 선점이 시도 횟수를
     * 같은 문장에서 올리므로 마지막으로 허용된 시도가 <b>선점되는 순간</b> 이 조건에 걸렸다. 그러면
     * 그 시도가 실제로 끝내고 돌아와 적는 {@code finish}는 {@code WHERE status = 'RUNNING'}에 막혀
     * 아무 행도 고치지 못한다 -- 모델은 불렸고 제안도 저장됐는데 잡은 실패로 남는다.
     *
     * <p>워커가 죽어 멈춰 선 {@code RUNNING}은 잃어버리지 않는다. {@code findStaleRunning}이 그것을
     * {@code PENDING}으로 되돌리므로 다음 회차에 여기로 온다. 시간 예산을 넘긴 것은 상태를 가리지
     * 않는 {@code findExpired}가 따로 본다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.status = 'PENDING' AND j.attempts >= :maxAttempts
             ORDER BY j.queuedAt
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
    /**
     * 붙잡아 둔 요청이 있는 사용자들. 사람 단위로 접어서 돌려주므로 보관함에 몇 건이 들어 있든 한 줄이다.
     *
     * <p>정렬을 두는 이유는 페이지가 회차마다 흔들리지 않게 하기 위해서다 — 순서가 없으면 같은
     * 사용자가 매번 앞에 오는지도, 뒤에 밀린 사용자가 언젠가 뽑히는지도 보장되지 않는다.
     */
    @Query("SELECT DISTINCT j.userId FROM InterpretationJobEntity j WHERE j.status = 'HELD' ORDER BY j.userId")
    List<UUID> findUserIdsWithHeldJobs(Pageable pageable);

    @Query("SELECT count(j) FROM InterpretationJobEntity j WHERE j.userId = :userId AND j.status = 'HELD'")
    long countHeld(@Param("userId") UUID userId);

    /**
     * 이 사용자의 한도 칸을 잠근다. 잡을 곳은 자문 잠금(advisory lock)이라 잠글 행이 없어도 되고,
     * 트랜잭션이 끝나면 저절로 풀린다.
     *
     * <p><b>왜 잠그냐면, 셀 것이 아직 없기 때문이다.</b> 한도는 "이 구간에 깎은 행이 몇 개인가"라
     * 막아야 할 것은 <b>아직 존재하지 않는 행</b>이다. 조건부 UPDATE도 유니크 인덱스도 없는 행을
     * 가리키지 못한다 -- 그래서 이 하나만 잠금으로 간다. 잠그는 범위는 사용자 하나이고 그 안에서
     * 하는 일은 세기와 INSERT 한 번뿐이라, 다른 사용자의 요청은 서로 기다리지 않는다.
     *
     * <p>키는 사용자 id에서 뽑은 정수 하나다. 서로 다른 사용자가 같은 키로 겹치면 잠깐 줄을 서게
     * 될 뿐 틀린 답이 나오지는 않는다.
     */
    /**
     * 이번 구간에 AI에 쓴 비용(달러) — 사용자가 보낸 요청과 메신저 자동 분석을 합친 것. 제공자가 비용을 알려 주지 않은
     * 줄(OpenAI 직접)은 토큰 수에 값을 곱해 센다.
     */
    @Query(
            value =
                    """
                    SELECT COALESCE(SUM(COALESCE(cost_usd,
                               input_tokens * CAST(:inputPerToken AS NUMERIC)
                               + output_tokens * CAST(:outputPerToken AS NUMERIC))), 0)
                    FROM ai_usage_records
                    WHERE user_id = :userId
                      AND called_at >= :startsAt
                      AND called_at < :resetsAt
                    """,
            nativeQuery = true)
    BigDecimal sumAiCostUsd(
            @Param("userId") UUID userId,
            @Param("startsAt") OffsetDateTime startsAt,
            @Param("resetsAt") OffsetDateTime resetsAt,
            @Param("inputPerToken") BigDecimal inputPerToken,
            @Param("outputPerToken") BigDecimal outputPerToken);

    /**
     * 받아 두었지만 아직 모델을 부르지 않은(또는 부르는 중인) 잡 수. 예산은 이것마다 최악 비용을 잡아 둔다. AI 대화의 기다리는
     * 묶음({@code WAITING})도 곧 모델을 부르므로 센다.
     */
    @Query(
            value =
                    """
                    SELECT count(*) FROM interpretation_jobs
                    WHERE user_id = :userId
                      AND status IN ('PENDING', 'RUNNING', 'WAITING')
                    """,
            nativeQuery = true)
    long countAwaitingModel(@Param("userId") UUID userId);

    /** 이 묶음으로 이 연동 몫의 요청이 이미 있는지. {@code ux_interpretation_jobs_source_bundle}과 같은 판정이다. */
    boolean existsBySourceBundleIdAndSourceConnectionId(UUID sourceBundleId, UUID sourceConnectionId);

    /**
     * 이 사람의 기다리는 묶음. 줄에 선 차례(한도를 깎은 때, 같으면 id)다 — 보관함에서 푼 묶음은 만든 때가 한참 전이라 만든 때나
     * id로 줄을 세우면 먼저 와 기다리던 묶음을 새치기한다.
     */
    @Query(
            """
            SELECT j FROM InterpretationJobEntity j
             WHERE j.userId = :userId AND j.status = 'WAITING'
             ORDER BY j.chargedAt, j.id
            """)
    List<InterpretationJobEntity> findWaiting(@Param("userId") UUID userId);

    /**
     * 이 사람의 대화 요청이 대기·실행 중인지. <b>대화 요청의 조건은 {@code InterpretationJob#conversational}과 같다</b> — 해석이고
     * (옛 행은 목적이 비어 있다), 다시 보낸 것이 아니고, 메신저 메시지에서 온 것이 아니고, 출처가 앱 안의 것이다.
     */
    @Query(
            value =
                    """
                    SELECT EXISTS (
                        SELECT 1 FROM interpretation_jobs
                         WHERE user_id = :userId
                           AND status IN ('PENDING', 'RUNNING')
                           AND (purpose IS NULL OR purpose = 'INTERPRET')
                           AND retried_from_job_id IS NULL
                           AND source_connection_id IS NULL
                           AND input_source IN (:inAppSources))
                    """,
            nativeQuery = true)
    boolean existsConversationInFlight(
            @Param("userId") UUID userId, @Param("inAppSources") Collection<String> inAppSources);

    /** 기다리는 묶음을 올린다. {@code WAITING}일 때만 고치므로 0행이면 이미 올라갔거나 없다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE InterpretationJobEntity j
               SET j.status = 'PENDING', j.queuedAt = :queuedAt
             WHERE j.id = :id AND j.status = 'WAITING'
            """)
    int promote(@Param("id") UUID id, @Param("queuedAt") OffsetDateTime queuedAt);

    /**
     * 기다리는 묶음이 있는데 앞에서 도는 대화 요청이 없는 사람들. 가장 오래 기다린 사람부터다. 대화 요청의 조건은
     * {@link #existsConversationInFlight}와 같다.
     */
    @Query(
            value =
                    """
                    SELECT w.user_id FROM interpretation_jobs w
                     WHERE w.status = 'WAITING'
                       AND NOT EXISTS (
                           SELECT 1 FROM interpretation_jobs j
                            WHERE j.user_id = w.user_id
                              AND j.status IN ('PENDING', 'RUNNING')
                              AND (j.purpose IS NULL OR j.purpose = 'INTERPRET')
                              AND j.retried_from_job_id IS NULL
                              AND j.source_connection_id IS NULL
                              AND j.input_source IN (:inAppSources))
                     GROUP BY w.user_id
                     ORDER BY min(w.charged_at)
                     LIMIT :limit
                    """,
            nativeQuery = true)
    List<UUID> findUserIdsWithIdleWaiting(
            @Param("inAppSources") Collection<String> inAppSources, @Param("limit") int limit);

    /** 이 사람이 이 일정을 분석하는 잡이 대기·실행 중인지. {@code jobId}(보관함에서 푸는 잡 자신)는 빼고 본다. */
    @Query(
            value =
                    """
                    SELECT EXISTS (
                        SELECT 1 FROM interpretation_jobs
                         WHERE user_id = :userId
                           AND purpose = 'ANALYZE'
                           AND target_schedule_id = :scheduleId
                           AND status IN ('PENDING', 'RUNNING')
                           AND id <> :jobId)
                    """,
            nativeQuery = true)
    boolean existsActiveAnalysis(
            @Param("userId") UUID userId, @Param("scheduleId") UUID scheduleId, @Param("jobId") UUID jobId);

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:namespace, :key)) locked", nativeQuery = true)
    Integer lockQuota(@Param("namespace") int namespace, @Param("key") int key);
}

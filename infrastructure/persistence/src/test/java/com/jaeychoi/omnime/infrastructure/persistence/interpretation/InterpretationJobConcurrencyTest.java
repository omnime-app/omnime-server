package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.AnalysisInProgressException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotRetryableException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 한 사용자의 요청이 <b>겹쳐서</b> 들어올 때 저장소가 무엇을 약속하는지. 인메모리 페이크로는
 * 드러나지 않는다 — 상한도 재시도 유일함도 마지막에는 Postgres가 판정한다.
 *
 * <p>여기서 재현하는 사고는 둘 다 <b>돈이 나가는</b> 사고다. 상한을 넘긴 잡도, 원본 하나에 여덟 개가
 * 만들어진 재시도도, 통과한 만큼 모델을 부른다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 감싸 두면 스레드들이 서로의 쓰기를 보지
 * 못해 경합 자체가 일어나지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationJobConcurrencyTest {

    private static final Instant NOW = Instant.parse("2026-09-05T00:00:00Z");
    private static final Instant MONTH_STARTS_AT = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant MONTH_RESETS_AT = Instant.parse("2026-10-01T00:00:00Z");
    private static final int CONCURRENT_REQUESTS = 8;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private InterpretationJobJpaRepository jobJpaRepository;

    @Autowired
    private InterpretationJobMessageJpaRepository messageJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private InterpretationJobRepository jobs;
    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        jobs = new JpaInterpretationJobRepository(jobJpaRepository, messageJpaRepository, transactions);
        userId = insertUser();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretation_jobs")
                .executeUpdate());
    }

    /**
     * 상한 3에 여덟이 한꺼번에 들어온다. 세고 나서 저장하던 시절에는 <b>여덟이 모두 "아직 0건"을
     * 읽어</b> 전부 통과했다 — 넘는 양이 우리가 정하는 값이 아니라 부르는 쪽의 스레드 수였다.
     */
    @Test
    void letsExactlyTheQuotaThroughWhenRequestsArriveTogether() throws Exception {
        int limit = 3;

        List<Optional<InterpretationJob>> results = allAtOnce(
                CONCURRENT_REQUESTS,
                () -> jobs.saveIfWithinQuota(submitted(), limit, MONTH_STARTS_AT, MONTH_RESETS_AT));

        assertThat(results.stream().filter(Optional::isPresent).count())
                .as("통과한 요청 하나하나가 모델 호출이다")
                .isEqualTo(limit);
        assertThat(jobs.countChargedWithin(userId, MONTH_STARTS_AT, MONTH_RESETS_AT))
                .isEqualTo(limit);
    }

    /**
     * 같은 원본을 여덟 번 다시 보낸다. 미리 읽어 보는 검사(findAlreadyRetried)는 방금 읽은 값을 보는
     * 것이라 여덟을 모두 통과시켰다. 판정은 부분 유니크 인덱스가 한다.
     */
    @Test
    void letsOnlyOneRetryThroughForTheSameOriginal() throws Exception {
        InterpretationJob original = jobs.save(submitted());
        AtomicInteger refused = new AtomicInteger();

        List<Optional<InterpretationJob>> results = allAtOnce(CONCURRENT_REQUESTS, () -> {
            try {
                return jobs.saveIfWithinQuota(
                        InterpretationJob.retryOf(original, "다시 봐 주세요", NOW),
                        CONCURRENT_REQUESTS + 1,
                        MONTH_STARTS_AT,
                        MONTH_RESETS_AT);
            } catch (InterpretationJobNotRetryableException alreadyRetried) {
                refused.incrementAndGet();
                return Optional.empty();
            }
        });

        assertThat(results.stream().filter(Optional::isPresent).count())
                .as("원본 하나에 살아 있는 재시도는 하나뿐이다")
                .isEqualTo(1);
        assertThat(refused.get()).isEqualTo(CONCURRENT_REQUESTS - 1);
    }

    /**
     * 같은 일정의 분석을 여덟 번 동시에 누른다. 대기·실행 중인 분석이 있는지 보는 것은 한도를 세는 <b>같은 자문 잠금</b> 안이라
     * 하나만 저장되고 나머지는 한도를 깎지 않고 거절된다. 잠금 밖에서 먼저 봤다면 여덟이 모두 "없음"을 읽었다.
     */
    @Test
    void letsOnlyOneAnalysisOfTheSameScheduleThrough() throws Exception {
        UUID scheduleId = insertSchedule();
        AtomicInteger refused = new AtomicInteger();

        List<Optional<InterpretationJob>> results = allAtOnce(CONCURRENT_REQUESTS, () -> {
            try {
                return jobs.saveIfWithinQuota(
                        InterpretationJob.analysis(userId, scheduleId, "메모", NOW),
                        CONCURRENT_REQUESTS + 1,
                        MONTH_STARTS_AT,
                        MONTH_RESETS_AT);
            } catch (AnalysisInProgressException alreadyRunning) {
                refused.incrementAndGet();
                return Optional.empty();
            }
        });

        assertThat(results.stream().filter(Optional::isPresent).count()).isEqualTo(1);
        assertThat(refused.get()).isEqualTo(CONCURRENT_REQUESTS - 1);
        assertThat(jobs.countChargedWithin(userId, MONTH_STARTS_AT, MONTH_RESETS_AT))
                .as("거절된 쪽은 한도를 깎지 않았다")
                .isEqualTo(1);
    }

    /** 끝난 분석, 다른 일정, 보관함에서 푸는 자기 자신은 막지 않는다. */
    @Test
    void doesNotBlockAFinishedAnalysisAnotherScheduleOrTheResumedJobItself() {
        UUID scheduleId = insertSchedule();
        InterpretationJob first = jobs.saveIfWithinQuota(
                        InterpretationJob.analysis(userId, scheduleId, "메모", NOW), 10, MONTH_STARTS_AT, MONTH_RESETS_AT)
                .orElseThrow();
        jobs.claim(first.id(), NOW);
        jobs.finishNoSchedule(first.id(), InterpretationFailureReason.NOTHING_TO_CHANGE, NOW);

        InterpretationJob again = jobs.saveIfWithinQuota(
                        InterpretationJob.analysis(userId, scheduleId, "고친 메모", NOW),
                        10,
                        MONTH_STARTS_AT,
                        MONTH_RESETS_AT)
                .orElseThrow();
        assertThat(jobs.saveIfWithinQuota(
                        InterpretationJob.analysis(userId, insertSchedule(), "메모", NOW),
                        10,
                        MONTH_STARTS_AT,
                        MONTH_RESETS_AT))
                .isPresent();
        assertThat(jobs.saveIfWithinQuota(again, 10, MONTH_STARTS_AT, MONTH_RESETS_AT))
                .as("같은 잡을 다시 저장하는 것(보관함에서 풀기)은 자기 자신에 걸리지 않는다")
                .isPresent();
    }

    /**
     * 끝내는 쪽도 겹친다. 스윕이 시도를 죽인 뒤에 워커가 결과를 들고 돌아오는 경우인데, 예전에는
     * {@code finish}가 아무 행도 고치지 못한 채 성공처럼 끝났다 — 모델은 불렸고 제안도 저장됐는데
     * 사용자는 실패했다고 들었다. 이제는 <b>적었는지를 돌려준다.</b>
     */
    @Test
    void tellsTheCallerThatTheJobWasAlreadyFinishedElsewhere() {
        InterpretationJob job = jobs.save(submitted());
        assertThat(jobs.claim(job.id(), NOW)).isTrue();
        assertThat(jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW))
                .isTrue();

        assertThat(jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW))
                .as("두 번째로 도착한 결과는 아무것도 덮지 않았다는 것을 알아야 한다")
                .isFalse();
    }

    private InterpretationJob submitted() {
        return InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false);
    }

    /**
     * 모두가 같은 순간에 출발하게 만든다. 하나씩 부르면 앞선 요청이 이미 커밋한 뒤라 경합이 일어나지
     * 않고, 고치기 전의 코드도 그대로 통과한다.
     */
    private <T> List<T> allAtOnce(int threads, Callable<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<T> results = new java.util.ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID insertSchedule() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status)
                        VALUES (:id, :userId, CAST('\\x01' AS bytea), NOW(), 'Asia/Seoul', 'ACTIVE')
                        """)
                .setParameter("id", id)
                .setParameter("userId", userId)
                .executeUpdate());
        return id;
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}

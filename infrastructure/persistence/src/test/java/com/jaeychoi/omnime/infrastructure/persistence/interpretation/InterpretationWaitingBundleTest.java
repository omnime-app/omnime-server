package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.PromoteWaitingBundle;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * AI 대화의 기다리는 묶음을 실제 Postgres로 본다 — 대화 요청을 가르는 SQL이 도메인의 판정과 같은지, 그리고 <b>말을 붙이는 것과
 * 묶음을 올려 보내는 것이 겹쳐도 말이 사라지지 않는지</b>. 둘 다 인메모리 대역으로는 드러나지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 감싸 두면 스레드들이 서로의 쓰기를 보지 못해 경합이 일어나지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationWaitingBundleTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final int APPENDERS = 8;
    private static final int ROUNDS = 5;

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

    /** 커밋된 뒤에 실린 잡과, 실린 그 순간 그 잡에 든 말 수. 올라간 뒤에 말이 더 붙었는지를 여기서 가린다. */
    private final Map<UUID, Integer> messagesWhenQueued = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        jobs = new JpaInterpretationJobRepository(jobJpaRepository, messageJpaRepository, transactions);
        messagesWhenQueued.clear();
    }

    /** 도메인의 {@code conversational()}과 저장소의 SQL이 같은 잡을 대화 요청으로 본다. 어긋나면 줄이 엉뚱한 것에 막힌다. */
    @Test
    void agreesWithTheDomainOnWhichJobsAreConversationRequests() {
        UUID scheduleOwner = insertUser();
        UUID scheduleId = insertSchedule(scheduleOwner);
        List<InterpretationJob> kinds = List.of(
                typed(scheduleOwner, InterpretationEntryPoint.DIRECT, "글"),
                typed(scheduleOwner, InterpretationEntryPoint.VOICE, "말"),
                InterpretationJob.userSubmitted(
                        scheduleOwner,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, null, List.of("me/a.png"), List.of(), NOW, null),
                        false,
                        false),
                typed(scheduleOwner, InterpretationEntryPoint.SHARE, "공유"),
                new MessengerRows(entityManager, transactions).newBundleJob(scheduleOwner, "단톡방", NOW),
                InterpretationJob.analysis(scheduleOwner, scheduleId, "메모", NOW),
                InterpretationJob.splitSteps(scheduleOwner, scheduleId, "메모", NOW));

        for (InterpretationJob kind : kinds) {
            UUID userId = insertUser();
            InterpretationJob saved = jobs.save(copyFor(userId, kind));

            assertThat(jobs.hasConversationInFlight(userId))
                    .as("%s / %s", saved.inputSource(), saved.purpose())
                    .isEqualTo(saved.conversational());
        }

        UUID retrying = insertUser();
        InterpretationJob original =
                jobs.save(typed(retrying, InterpretationEntryPoint.DIRECT, "원본").held());
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(original, "보충", NOW));
        assertThat(retry.conversational()).isFalse();
        assertThat(jobs.hasConversationInFlight(retrying))
                .as("다시 보내기는 대화 줄을 막지 않는다")
                .isFalse();
    }

    /** 끝난 것·붙잡힌 것·기다리는 것은 앞에서 도는 것이 아니다. */
    @Test
    void countsOnlyPendingOrRunningRequestsAsInFlight() {
        UUID userId = insertUser();
        InterpretationJob done = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "끝난 것"));
        jobs.claim(done.id(), NOW);
        jobs.finishDone(done.id(), null, NOW);
        jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "붙잡힌 것").held());
        jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "기다리는 것").waiting());

        assertThat(jobs.hasConversationInFlight(userId)).isFalse();

        InterpretationJob running = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "도는 것"));
        jobs.claim(running.id(), NOW);
        assertThat(jobs.hasConversationInFlight(userId)).isTrue();
    }

    /** 줄은 한도를 깎은 때로 선다 — 보관함에서 푼 묶음은 만든 때가 한참 전이어도 뒤에 선다. */
    @Test
    void listsWaitingBundlesInTheOrderTheyJoinedTheLine() {
        UUID userId = insertUser();
        InterpretationJob resumedLater =
                jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "8월에 붙잡힌 것", NOW.minus(Duration.ofDays(30)))
                        .held()
                        .resumed(NOW.plusSeconds(20))
                        .waiting());
        InterpretationJob waitingFirst = jobs.save(
                typed(userId, InterpretationEntryPoint.DIRECT, "먼저 기다린 것", NOW).waiting());

        assertThat(jobs.findWaiting(userId))
                .extracting(InterpretationJob::id)
                .containsExactly(waitingFirst.id(), resumedLater.id());
    }

    @Test
    void promotesOnlyAWaitingBundleAndStampsWhenItStartedWaitingForTheWorker() {
        UUID userId = insertUser();
        InterpretationJob bundle = jobs.save(
                typed(userId, InterpretationEntryPoint.DIRECT, "기다리는 것").waiting());

        assertThat(jobs.promote(bundle.id(), NOW.plusSeconds(5))).isTrue();
        assertThat(jobs.promote(bundle.id(), NOW.plusSeconds(6))).as("이미 올라갔다").isFalse();

        InterpretationJob promoted = jobs.findById(bundle.id()).orElseThrow();
        assertThat(promoted.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(promoted.queuedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    /** 앞에서 도는 대화 요청이 있는 사람은 되찾을 대상이 아니다 — 그 요청이 끝날 때 올라간다. */
    @Test
    void findsOnlyUsersWhoseBundlesWaitWithNothingAhead() {
        UUID orphaned = insertUser();
        jobs.save(typed(orphaned, InterpretationEntryPoint.DIRECT, "홀로 기다리는 것").waiting());
        UUID busy = insertUser();
        jobs.save(typed(busy, InterpretationEntryPoint.DIRECT, "도는 것"));
        jobs.save(typed(busy, InterpretationEntryPoint.DIRECT, "그 뒤에 기다리는 것").waiting());
        UUID sharing = insertUser();
        jobs.save(typed(sharing, InterpretationEntryPoint.SHARE, "공유만 도는 중"));
        jobs.save(typed(sharing, InterpretationEntryPoint.DIRECT, "기다리는 것").waiting());

        assertThat(jobs.findUserIdsWithIdleWaiting(100))
                .contains(orphaned, sharing)
                .doesNotContain(busy);
    }

    /**
     * 앞의 요청이 끝나 묶음이 올라가는 순간, 여덟 개의 말이 그 묶음에 붙으러 온다. 같은 한도 잠금 아래서 줄을 서므로 말은 올라가기
     * 전의 묶음에 붙거나(함께 읽힌다) 새 묶음으로 간다(다음에 읽힌다). <b>이미 올라간 묶음에 붙어 읽히지 않는 말은 없어야 한다.</b>
     */
    @Test
    void neverLosesAMessageWhenAppendsRaceThePromotion() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            UUID userId = insertUser();
            InterpretationJob ahead = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "앞의 요청"));
            jobs.claim(ahead.id(), NOW);
            InterpretationJob bundle = jobs.save(
                    typed(userId, InterpretationEntryPoint.DIRECT, "기다리는 말").waiting());
            EnqueueInterpretation enqueue = new EnqueueInterpretation(
                    slowToSave(jobs),
                    recordingQueue(),
                    afterCommit(),
                    new InterpretationQuota(
                            jobs,
                            new CalendarMonthQuotaPeriods(
                                    user -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                            1_000),
                    new InterpretationTextLimit(anyone -> 100_000),
                    Clock.fixed(NOW, ZoneOffset.UTC));
            PromoteWaitingBundle promote =
                    new PromoteWaitingBundle(jobs, recordingQueue(), afterCommit(), Clock.fixed(NOW, ZoneOffset.UTC));

            List<Callable<Object>> work = new ArrayList<>();
            work.add(() -> {
                jobs.finishDone(ahead.id(), null, NOW);
                return promote.promote(userId);
            });
            for (int index = 0; index < APPENDERS; index++) {
                String text = "이어 보낸 말 " + index;
                work.add(() -> enqueue.enqueueUserSubmitted(
                        userId, InterpretationEntryPoint.DIRECT, null, text, List.of(), List.of(), false, false));
            }
            allAtOnce(work);

            InterpretationJob promoted = jobs.findById(bundle.id()).orElseThrow();
            assertThat(promoted.status()).isEqualTo(InterpretationJobStatus.PENDING);
            assertThat(promoted.messages())
                    .as("올라간 뒤에 붙은 말은 워커가 이미 읽기 시작한 요청에 섞여 읽히지 않는다")
                    .hasSize(messagesWhenQueued.get(bundle.id()));
            List<InterpretationJob> waiting = jobs.findWaiting(userId);
            assertThat(waiting).hasSizeLessThanOrEqualTo(1);
            int gathered = promoted.messages().size()
                    + waiting.stream().mapToInt(job -> job.messages().size()).sum();
            assertThat(gathered).as("처음 기다리던 말 하나와 이어 보낸 여덟").isEqualTo(1 + APPENDERS);
        }
    }

    /**
     * 말을 붙이는 쪽이 묶음을 읽은 뒤 저장하기까지 틈을 벌린다. 틈이 좁으면 잠금이 없어도 경합이 거의 일어나지 않아 이 시험이
     * 아무것도 증명하지 못한다 — 잠금이 이 틈을 닫는다는 것을 보려면 틈이 있어야 한다.
     */
    private static InterpretationJobRepository slowToSave(InterpretationJobRepository delegate) {
        return (InterpretationJobRepository) Proxy.newProxyInstance(
                InterpretationJobRepository.class.getClassLoader(),
                new Class<?>[] {InterpretationJobRepository.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("save")) {
                        Thread.sleep(20);
                    }
                    try {
                        return method.invoke(delegate, arguments);
                    } catch (InvocationTargetException thrown) {
                        throw thrown.getCause();
                    }
                });
    }

    private InterpretationJobQueue recordingQueue() {
        return new InterpretationJobQueue() {
            @Override
            public void enqueue(UUID jobId) {
                messagesWhenQueued.put(
                        jobId, jobs.findById(jobId).orElseThrow().messages().size());
            }

            @Override
            public Optional<UUID> poll(Duration timeout) {
                return Optional.empty();
            }
        };
    }

    /** 운영의 것과 같은 규칙 — 트랜잭션 안이면 커밋 뒤로 미루고, 밖이면 곧바로 한다. */
    private static AfterCommit afterCommit() {
        return action -> {
            if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                action.run();
                return;
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        };
    }

    private static InterpretationJob typed(UUID userId, InterpretationEntryPoint entryPoint, String text) {
        return typed(userId, entryPoint, text, NOW);
    }

    private static InterpretationJob typed(UUID userId, InterpretationEntryPoint entryPoint, String text, Instant at) {
        return InterpretationJob.userSubmitted(
                userId,
                entryPoint,
                new InterpretationMessage(null, text, List.of(), List.of(), at, null),
                false,
                false);
    }

    /** 같은 모양의 잡을 다른 사용자 것으로. 판정마다 사람을 따로 둬야 서로의 잡이 섞이지 않는다. */
    private static InterpretationJob copyFor(UUID userId, InterpretationJob kind) {
        return new InterpretationJob(
                kind.id(),
                userId,
                kind.inputSource(),
                kind.messages(),
                kind.roomOrigin(),
                kind.retriedFromJobId(),
                kind.retryDepth(),
                kind.status(),
                kind.attempts(),
                kind.lastError(),
                kind.failureReason(),
                kind.interpretationId(),
                kind.createdAt(),
                kind.chargedAt(),
                kind.queuedAt(),
                kind.startedAt(),
                kind.finishedAt(),
                kind.purpose(),
                kind.targetScheduleId(),
                kind.acceptsStepEdits(),
                kind.acceptsRenames());
    }

    private static void allAtOnce(List<Callable<Object>> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(work.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> each : work) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return each.call();
                }));
            }
            start.countDown();
            for (Future<Object> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID insertSchedule(UUID userId) {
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
                .setParameter("nickname", "대화-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}

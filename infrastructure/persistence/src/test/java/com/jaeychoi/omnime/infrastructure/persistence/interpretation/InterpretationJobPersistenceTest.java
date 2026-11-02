package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.DuplicateInterpretationMessageException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 잡 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다. 특히 선점 —
 * 워커를 여러 대로 늘려도 되는지가 이 UPDATE 한 문장의 원자성에 달려 있고, 인메모리 페이크로는
 * 증명되지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 워커 경로에도 감싸는 트랜잭션이 없고,
 * 조건부 UPDATE가 각각 자기 트랜잭션에서 커밋되어야 동시성이 실제와 같게 재현된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationJobPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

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
        jobs = new JpaInterpretationJobRepository(
                jobJpaRepository, messageJpaRepository, new TransactionTemplate(transactionManager));
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
        // 롤백이 없어(NOT_SUPPORTED) 테이블이 테스트 사이에 남는다. 스윕 질의는 "전부"를 보므로
        // 앞 테스트가 남긴 잡이 섞이면 무엇을 골랐는지 정확히 확인할 수 없다.
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretation_jobs")
                .executeUpdate());
    }

    @Test
    void roundTripsAJobWithItsObjectKeys() {
        InterpretationJob saved = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, null, List.of("me/a.png", "me/b.jpg"), List.of(), NOW, null),
                false,
                false));

        InterpretationJob found = jobs.findById(saved.id()).orElseThrow();
        assertThat(found.inputSource()).isEqualTo("image");
        assertThat(found.objectKeys()).containsExactly("me/a.png", "me/b.jpg");
        assertThat(found.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(found.createdAt()).isEqualTo(NOW);
    }

    /**
     * 말 여럿이 보낸 차례 그대로 돌아온다 — 글·사진·메모·보낸 때·앱이 붙인 id까지. 같은 잡을 다시 저장해도(보관함에 넣고 풀
     * 때처럼) 말이 두 벌이 되지 않는다.
     */
    @Test
    void roundTripsSeveralMessagesInTheOrderTheyWereSent() {
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob job = jobs.save(jobOf(List.of(
                new InterpretationMessage(
                        clientMessageId,
                        "내일 3시 회의",
                        List.of("me/1.png"),
                        List.of(new WrittenNote("자료 챙기기", NOW.minus(Duration.ofDays(2)))),
                        NOW,
                        null),
                new InterpretationMessage(
                        null, "장소는 강남", List.of("me/2.png", "me/3.png"), List.of(), NOW.plusSeconds(90), null),
                new InterpretationMessage(null, null, List.of(), List.of(), NOW.plusSeconds(95), null))));

        jobs.save(jobs.findById(job.id()).orElseThrow().held());

        InterpretationJob found = jobs.findById(job.id()).orElseThrow();
        assertThat(found.messages()).containsExactlyElementsOf(job.messages());
        assertThat(found.objectKeys()).containsExactly("me/1.png", "me/2.png", "me/3.png");
        assertThat(found.status()).isEqualTo(InterpretationJobStatus.HELD);
    }

    /** 고른 모임·일정이 자리·회차 날짜까지 그대로 돌아온다. 고르지 않은 말은 빈 채로 돌아온다. */
    @Test
    void roundTripsTheMentionsOfAMessage() {
        UUID teamId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        List<MessageMention> mentions = List.of(
                MessageMention.team(teamId, 0, 6), MessageMention.schedule(scheduleId, LocalDate.of(2026, 9, 5), 7, 6));
        InterpretationJob job = jobs.save(jobOf(List.of(
                new InterpretationMessage(null, "@러닝 크루 #한강 러닝 8시로", List.of(), List.of(), NOW, null, mentions),
                new InterpretationMessage(null, "고르지 않은 말", List.of(), List.of(), NOW.plusSeconds(5), null))));

        InterpretationJob found = jobs.findById(job.id()).orElseThrow();

        assertThat(found.messages().get(0).mentions()).containsExactlyElementsOf(mentions);
        assertThat(found.messages().get(1).mentions()).isEmpty();
    }

    /** 앱이 실은 기기 문맥이 화면 설정 값까지 그대로 돌아온다. 싣지 않은 말(메신저·옛 요청)은 빈 채로 돌아온다. */
    @Test
    void roundTripsTheDeviceContextOfAMessage() {
        DeviceContext device = DeviceContext.of(new DeviceContext.Settings(
                "dusk", 4, DayOfWeek.SUNDAY, Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), false, true));
        InterpretationJob job = jobs.save(jobOf(List.of(
                new InterpretationMessage(
                        null, "글자 크게", List.of(), List.of(), NOW, null, List.of(), Optional.of(device)),
                new InterpretationMessage(null, "기기 문맥 없는 말", List.of(), List.of(), NOW.plusSeconds(5), null))));

        InterpretationJob found = jobs.findById(job.id()).orElseThrow();

        assertThat(found.messages().get(0).device()).contains(device);
        assertThat(found.messages().get(0).resent().device()).contains(device);
        assertThat(found.messages().get(1).device()).isEmpty();
    }

    /** 앱이 붙인 id로 그 말이 든 요청을 찾는다. id는 사람마다이다 — 남의 id로는 찾지 못한다. */
    @Test
    void findsTheRequestByTheIdTheAppGaveItsMessage() {
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(clientMessageId, "내일 3시", List.of(), List.of(), NOW, null),
                false,
                false));

        assertThat(jobs.findByClientMessageId(userId, clientMessageId)).get().satisfies(found -> {
            assertThat(found.id()).isEqualTo(job.id());
            assertThat(found.messages().getFirst().clientMessageId()).isEqualTo(clientMessageId);
        });
        assertThat(jobs.findByClientMessageId(userId, UUID.randomUUID())).isEmpty();
        assertThat(jobs.findByClientMessageId(UUID.randomUUID(), clientMessageId))
                .isEmpty();
    }

    /**
     * 같은 id의 말을 한도 잠금 안에서 다시 저장하려 하면 유니크 인덱스가 막고 도메인 예외로 돌아온다. 잡도 말도 남지 않는다 — 부르는
     * 쪽은 되돌린 뒤 먼저 들어간 요청을 찾는다.
     */
    @Test
    void refusesASecondRequestCarryingTheSameClientMessageId() {
        UUID clientMessageId = UUID.randomUUID();
        InterpretationMessage message =
                new InterpretationMessage(clientMessageId, "내일 3시", List.of(), List.of(), NOW, null);
        InterpretationJob first =
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, message, false, false);
        InterpretationJob second =
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, message, false, false);
        jobs.saveIfWithinQuota(first, 10, NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(1)));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        jobs.saveIfWithinQuota(second, 10, NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(1))))
                .isInstanceOf(DuplicateInterpretationMessageException.class);
        assertThat(jobs.findById(second.id())).isEmpty();
        assertThat(jobs.findByClientMessageId(userId, clientMessageId))
                .get()
                .extracting(InterpretationJob::id)
                .isEqualTo(first.id());
    }

    /** 보관함 한 페이지는 잡마다 제 말을 든다. 말은 잡 id 묶음 하나로 읽지만 서로 섞이지 않는다. */
    @Test
    void readsEachHeldRequestWithItsOwnMessages() {
        InterpretationJob older = jobs.save(InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, "먼저 보낸 것", List.of(), List.of(), NOW, null),
                        false,
                        false)
                .held());
        InterpretationJob newer = jobs.save(InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, "나중에 보낸 것", List.of("me/a.png"), List.of(), NOW, null),
                        false,
                        false)
                .held());

        assertThat(jobs.findHeldPage(userId, null, 10))
                .extracting(
                        InterpretationJob::id,
                        found -> found.messages().getFirst().text())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(newer.id(), "나중에 보낸 것"),
                        org.assertj.core.groups.Tuple.tuple(older.id(), "먼저 보낸 것"));
    }

    private InterpretationJob jobOf(List<InterpretationMessage> messages) {
        return new InterpretationJob(
                com.jaeychoi.omnime.support.common.UuidV7.generate(),
                userId,
                "image",
                messages,
                null,
                null,
                0,
                InterpretationJobStatus.PENDING,
                0,
                null,
                null,
                null,
                NOW,
                NOW,
                NOW,
                null,
                null,
                com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose.INTERPRET,
                null,
                false,
                false,
                null,
                null);
    }

    /** 다른 사용자의 잡은 존재하지 않는 것과 같다. */
    @Test
    void hidesAJobThatBelongsToSomeoneElse() {
        InterpretationJob saved = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false));

        assertThat(jobs.findByIdAndUserId(saved.id(), userId)).isPresent();
        assertThat(jobs.findByIdAndUserId(saved.id(), insertUser())).isEmpty();
    }

    /**
     * 워커 분리의 전제다. 같은 잡을 여러 워커가 동시에 집어도 선점에 성공하는 것은 하나뿐이어야
     * 하고, 시도 횟수도 한 번만 올라야 한다.
     */
    @Test
    void letsOnlyOneWorkerClaimTheSameJob() throws Exception {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false));

        int workers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            List<Callable<Boolean>> claims = java.util.Collections.nCopies(workers, () -> jobs.claim(job.id(), NOW));
            long won = pool.invokeAll(claims).stream()
                    .map(InterpretationJobPersistenceTest::get)
                    .filter(Boolean::booleanValue)
                    .count();
            assertThat(won).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        InterpretationJob claimed = jobs.findById(job.id()).orElseThrow();
        assertThat(claimed.status()).isEqualTo(InterpretationJobStatus.RUNNING);
        assertThat(claimed.attempts()).isEqualTo(1);
    }

    /** 이미 끝난 잡은 되돌아가지 않는다. */
    @Test
    void refusesToClaimOrReleaseAFinishedJob() {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(job.id(), NOW);
        jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        assertThat(jobs.claim(job.id(), NOW)).isFalse();
        assertThat(jobs.release(job.id(), "boom")).isFalse();
        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
    }

    /** 스윕이 여는 질의 둘. 아직 이른 잡은 건드리지 않는다. */
    @Test
    void findsOnlyTheJobsThatHaveBeenStuckLongEnough() {
        InterpretationJob stale = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "오래된 것", List.of(), List.of(), NOW, null),
                false,
                false));
        InterpretationJob fresh = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "방금 것", List.of(), List.of(), NOW.plusSeconds(120), null),
                false,
                false));
        InterpretationJob abandoned = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "버려진 것", List.of(), List.of(), NOW, null),
                false,
                false));
        jobs.claim(abandoned.id(), NOW);

        assertThat(jobs.findStalePending(NOW.plusSeconds(60), 100))
                .containsExactly(stale.id())
                .doesNotContain(fresh.id());
        assertThat(jobs.findStaleRunning(NOW.plusSeconds(60), 100)).containsExactly(abandoned.id());
    }

    @Test
    void pinsAnExhaustedJobToFailed() {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false));
        for (int attempt = 0; attempt < 3; attempt++) {
            jobs.claim(job.id(), NOW);
            jobs.release(job.id(), "openrouter is down");
        }

        assertThat(jobs.failExhausted(3, NOW, 100)).hasSize(1);

        InterpretationJob failed = jobs.findById(job.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(failed.lastError()).as("마지막 실패 원인을 한도 초과로 덮어쓰지 않는다").isEqualTo("openrouter is down");
    }

    /** 제공자의 재전송이 같은 메시지를 두 번 해석하게 두지 않는다. 판정은 부분 유니크 인덱스가 한다. */
    @Test
    void queuesAtMostOneJobPerReceivedMessage() {
        MessengerRows.Received received = rows().insertReceived(userId);

        assertThat(jobs.saveIfAbsent(MessengerRows.bundleJob(userId, received, null, "내일 3시에 회의", NOW)))
                .isPresent();
        assertThat(jobs.saveIfAbsent(MessengerRows.bundleJob(userId, received, null, "내일 3시에 회의", NOW)))
                .isEmpty();
    }

    /** 나눠 주다 죽은 묶음을 다시 나눠 줘도 같은 사람 몫은 하나다 — (묶음, 연동) 부분 유니크 인덱스가 한다. */
    @Test
    void queuesAtMostOneJobPerBundleAndConnection() {
        MessengerRows rows = rows();
        UUID connectionId = rows.insertConnection(userId);
        UUID bundleId = UUID.randomUUID();

        assertThat(jobs.saveIfAbsent(MessengerRows.bundleJob(
                        userId,
                        new MessengerRows.Received(connectionId, rows.insertMessage(connectionId)),
                        bundleId,
                        "내일 3시에 회의",
                        NOW)))
                .isPresent();
        assertThat(jobs.saveIfAbsent(MessengerRows.bundleJob(
                        userId,
                        new MessengerRows.Received(connectionId, rows.insertMessage(connectionId)),
                        bundleId,
                        "내일 3시에 회의",
                        NOW)))
                .isEmpty();
    }

    /**
     * 방 묶음 요청은 연동·방·묶음을 잡에, 받아 둔 메시지·가명·올라온 시각을 말마다 들고 그대로 읽힌다. 말은 방에 올라온 차례다.
     */
    @Test
    void roundTripsTheRoomOriginAndEveryPostOfABundle() {
        MessengerRows rows = rows();
        UUID connectionId = rows.insertConnection(userId);
        UUID first = rows.insertMessage(connectionId);
        UUID second = rows.insertMessage(connectionId);
        RoomOrigin origin = new RoomOrigin(connectionId, "room-1", UUID.randomUUID(), null);
        InterpretationJob saved = jobs.save(InterpretationJob.fromRoom(
                userId,
                "slack",
                origin,
                List.of(
                        InterpretationMessage.posted("목요일 어때", NOW, new RoomPost(first, "A")),
                        InterpretationMessage.posted("금요일 7시", NOW.plusSeconds(60), new RoomPost(second, "B"))),
                NOW));

        InterpretationJob found = jobs.findById(saved.id()).orElseThrow();

        assertThat(found.roomOrigin()).isEqualTo(origin);
        assertThat(found.messages())
                .extracting(InterpretationMessage::text, InterpretationMessage::sentAt, InterpretationMessage::post)
                .containsExactly(
                        tuple("목요일 어때", NOW, new RoomPost(first, "A")),
                        tuple("금요일 7시", NOW.plusSeconds(60), new RoomPost(second, "B")));
    }

    /** 연동을 끊으면(행을 지우면) 그 연동으로 받은 요청도 함께 지워진다 — 받아 둔 메시지와 같은 규칙이다. */
    @Test
    void deletesRoomJobsWithTheirConnection() {
        MessengerRows rows = rows();
        MessengerRows.Received received = rows.insertReceived(userId);
        InterpretationJob saved =
                jobs.save(MessengerRows.bundleJob(userId, received, UUID.randomUUID(), "내일 3시에 회의", NOW));

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM integration_connections WHERE id = :id")
                .setParameter("id", received.connectionId())
                .executeUpdate());

        assertThat(jobs.findById(saved.id())).isEmpty();
    }

    /** 직접 입력은 원본 메시지가 없다. NULL이 유니크에 걸려 두 번째 해석이 막히면 안 된다. */
    @Test
    void letsManyDirectJobsExistWithoutASourceMessage() {
        assertThat(jobs.saveIfAbsent(InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, "하나", List.of(), List.of(), NOW, null),
                        false,
                        false)))
                .isPresent();
        assertThat(jobs.saveIfAbsent(InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, "둘", List.of(), List.of(), NOW, null),
                        false,
                        false)))
                .isPresent();
    }

    private static boolean get(Future<Boolean> future) {
        try {
            return future.get(Duration.ofSeconds(10).toSeconds(), java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("claim was interrupted", e);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException("claim did not finish", e);
        }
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

    private MessengerRows rows() {
        return new MessengerRows(entityManager, transactions);
    }
}

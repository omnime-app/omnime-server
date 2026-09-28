package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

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
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * AI 대화의 조회 둘(한 페이지, 경계를 정하는 만든 때 목록)을 실제 Postgres로 본다 — 턴을 가르는 SQL이 도메인의
 * {@code inConversation()}과 같은지, {@code since} 경계와 id 커서가 맞는지. 인메모리 대역은 도메인의 판정을 그대로 쓰므로 둘이
 * 어긋나는 것은 여기서만 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationConversationPageTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final Instant SINCE = NOW.minus(Duration.ofDays(1));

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

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        jobs = new JpaInterpretationJobRepository(jobJpaRepository, messageJpaRepository, transactions);
    }

    /**
     * 도메인의 {@code inConversation()}과 두 SQL이 같은 잡을 턴으로 본다. 글·사진·음성·메모·기다리는 묶음·붙잡힌 것·분석은 턴이고,
     * 공유하기·메신저·하위 작업 나누기·다시 보내기는 아니다.
     */
    @Test
    void agreesWithTheDomainOnWhichJobsAreTurns() {
        UUID scheduleOwner = insertUser();
        UUID scheduleId = insertSchedule(scheduleOwner);
        List<Function<UUID, InterpretationJob>> kinds = List.of(
                userId -> typed(userId, InterpretationEntryPoint.DIRECT, "글", NOW),
                userId -> typed(userId, InterpretationEntryPoint.VOICE, "말", NOW),
                userId -> InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, null, List.of("me/a.png"), List.of(), NOW, null),
                        false,
                        false),
                userId -> InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(
                                null, null, List.of(), List.of(new WrittenNote("메모", NOW.minusSeconds(60))), NOW, null),
                        false,
                        false),
                userId -> typed(userId, InterpretationEntryPoint.DIRECT, "기다리는 것", NOW)
                        .waiting(),
                userId -> typed(userId, InterpretationEntryPoint.DIRECT, "붙잡힌 것", NOW)
                        .held(),
                userId -> InterpretationJob.analysis(userId, scheduleId, "메모", NOW),
                userId -> typed(userId, InterpretationEntryPoint.SHARE, "공유", NOW),
                userId -> new MessengerRows(entityManager, transactions).newBundleJob(userId, "단톡방", NOW),
                userId -> InterpretationJob.splitSteps(userId, scheduleId, "메모", NOW));

        for (Function<UUID, InterpretationJob> kind : kinds) {
            UUID userId = insertUser();
            InterpretationJob saved = jobs.save(kind.apply(userId));

            assertThat(!jobs.findConversationPage(userId, SINCE, null, 10).isEmpty())
                    .as("page: %s / %s / %s", saved.inputSource(), saved.purpose(), saved.status())
                    .isEqualTo(saved.inConversation());
            assertThat(!jobs.findConversationTimes(userId, SINCE).isEmpty())
                    .as("times: %s / %s / %s", saved.inputSource(), saved.purpose(), saved.status())
                    .isEqualTo(saved.inConversation());
        }
        assertThat(kinds.stream().map(kind -> kind.apply(scheduleOwner)).filter(InterpretationJob::inConversation))
                .as("일곱은 턴이고 셋은 아니다")
                .hasSize(7);

        UUID retrying = insertUser();
        InterpretationJob original = jobs.save(
                typed(retrying, InterpretationEntryPoint.DIRECT, "원본", NOW).held());
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(original, "보충", NOW));
        assertThat(retry.inConversation()).isFalse();
        assertThat(jobs.findConversationPage(retrying, SINCE, null, 10))
                .extracting(InterpretationJob::id)
                .as("다시 보내기는 턴이 아니다")
                .containsExactly(original.id());
    }

    /** 목적 칸이 비어 있는 옛 행은 해석이다 — 앱에서 보낸 것이면 턴이다. */
    @Test
    void readsAnOldRowWithoutAPurposeAsAnInterpretation() {
        UUID userId = insertUser();
        InterpretationJob old = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "옛 요청", NOW));
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("UPDATE interpretation_jobs SET purpose = NULL WHERE id = :id")
                .setParameter("id", old.id())
                .executeUpdate());

        assertThat(jobs.findConversationPage(userId, SINCE, null, 10))
                .extracting(InterpretationJob::id)
                .containsExactly(old.id());
    }

    /** {@code since} 정각은 들고 그 1초 앞은 빠진다. 만든 때 목록은 오래된 것부터다. */
    @Test
    void cutsAtSinceAndListsTimesOldestFirst() {
        UUID userId = insertUser();
        jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "앞", SINCE.minusSeconds(1)));
        InterpretationJob atSince = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "정각", SINCE));
        InterpretationJob later = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "나중", NOW));

        assertThat(jobs.findConversationPage(userId, SINCE, null, 10))
                .extracting(InterpretationJob::id)
                .containsExactly(later.id(), atSince.id());
        assertThat(jobs.findConversationTimes(userId, SINCE)).containsExactly(SINCE, NOW);
    }

    /** 새것부터 id 커서로 자른다. 말도 함께 온다. */
    @Test
    void pagesNewestFirstByIdWithTheirMessages() {
        UUID userId = insertUser();
        List<UUID> sent = IntStream.range(0, 5)
                .mapToObj(index -> jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "말 " + index, NOW))
                        .id())
                .toList();

        List<InterpretationJob> first = jobs.findConversationPage(userId, SINCE, null, 3);
        List<InterpretationJob> rest =
                jobs.findConversationPage(userId, SINCE, first.getLast().id(), 3);

        assertThat(first).extracting(InterpretationJob::id).containsExactly(sent.get(4), sent.get(3), sent.get(2));
        assertThat(rest).extracting(InterpretationJob::id).containsExactly(sent.get(1), sent.get(0));
        assertThat(first.getFirst().messages())
                .extracting(InterpretationMessage::text)
                .containsExactly("말 4");
    }

    /**
     * 대화의 앞 턴 — 읽는 요청보다 먼저 만든 턴 중 끝난 것(DONE·NO_SCHEDULE·FAILED)만, 새것부터 상한까지. 붙잡힌 것·기다리는 것·대기는
     * 빠지고, 읽는 요청 자신과 그 뒤의 턴도 빠진다. 턴이 아닌 요청(메신저)도 빠진다.
     */
    @Test
    void listsTheFinishedTurnsBeforeTheRequestNewestFirst() {
        UUID userId = insertUser();
        InterpretationJob done = finished(jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "끝남", NOW)), "DONE");
        jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "붙잡힘", NOW).held());
        InterpretationJob nothing =
                finished(jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "빈손", NOW)), "NO_SCHEDULE");
        finished(jobs.save(new MessengerRows(entityManager, transactions).newBundleJob(userId, "단톡방", NOW)), "DONE");
        InterpretationJob failed =
                finished(jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "실패", NOW)), "FAILED");
        InterpretationJob reading = jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "읽는 것", NOW));
        finished(jobs.save(typed(userId, InterpretationEntryPoint.DIRECT, "뒤의 것", NOW)), "DONE");

        assertThat(jobs.findFinishedConversationTurns(userId, SINCE, reading.id(), 3))
                .extracting(InterpretationJob::id)
                .containsExactly(failed.id(), nothing.id(), done.id());
        assertThat(jobs.findFinishedConversationTurns(userId, SINCE, reading.id(), 2))
                .extracting(InterpretationJob::id)
                .containsExactly(failed.id(), nothing.id());
        assertThat(jobs.findFinishedConversationTurns(userId, NOW.plusSeconds(1), reading.id(), 3))
                .isEmpty();
    }

    private InterpretationJob finished(InterpretationJob job, String status) {
        transactions.executeWithoutResult(tx -> entityManager
                .createNativeQuery("UPDATE interpretation_jobs SET status = :status WHERE id = :id")
                .setParameter("status", status)
                .setParameter("id", job.id())
                .executeUpdate());
        return job;
    }

    private static InterpretationJob typed(UUID userId, InterpretationEntryPoint entryPoint, String text, Instant at) {
        return InterpretationJob.userSubmitted(
                userId,
                entryPoint,
                new InterpretationMessage(null, text, List.of(), List.of(), at, null),
                false,
                false);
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
                .setParameter("nickname", "대화턴-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}

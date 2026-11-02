package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 잡 저장소의 <b>범위 조건</b>만 따로 본다. 기록 페이징의 커서, 스윕이 시각으로 긁는 두 질의, 재시도
 * 사슬 — 셋 다 "어디까지 포함하는가"가 계약인데 그 계약은 실제 Postgres에서만 확인된다.
 *
 * <p>이 클래스가 노리는 것은 두 종류의 사고다. 하나는 <b>준비 단계에서 통째로 죽는 질의</b>다 —
 * 조건을 끄려고 {@code :param IS NULL}을 쓰면 Postgres가 그 자리의 파라미터 타입을 정하지 못해
 * {@code could not determine data type of parameter $2}가 나고, 값이 null인지와 무관하게 매번
 * 난다. 다른 하나는 <b>경계에 정확히 걸친 행이 통째로 빠지는 것</b>이다 — 등호를 잘못 고르면 아무도
 * 오류를 보지 못한 채 결과만 조용히 비어 있다. 인메모리 페이크로는 둘 다 드러나지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 스윕 질의는 사용자를 가리지 않고 "전부"를
 * 보므로, 앞 테스트가 남긴 잡이 섞이면 무엇이 경계에 걸렸는지 가릴 수 없다 — 그래서 매번 비운다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationJobBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-02T00:00:00Z");
    private static final String TEXT = "text";
    private static final String SLACK = "slack";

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
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretation_jobs")
                .executeUpdate());
    }

    /**
     * 첫 페이지는 커서가 없다. <b>그 자리가 이 저장소를 한 번 죽인 모양이다</b> — 조건을 끄는 데
     * {@code :afterId IS NULL}을 쓰고 있어서, Postgres가 그 파라미터의 타입을 알아내지 못하면 기록
     * 화면이 통째로 열리지 않는다. 값이 null인 첫 페이지에서만 나는 것도 아니라 더 나쁘다.
     */
    /** 보낸 앱이 제목·종류 바꾸기를 그릴 줄 안다는 표시가 잡과 함께 오간다. 옛 행은 거짓이다. */
    @Test
    void remembersWhetherTheAppDrawsRenames() {
        InterpretationJob newApp = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "치과를 스케일링으로", List.of(), List.of(), NOW, null),
                true,
                true));
        InterpretationJob oldApp = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "치과를 스케일링으로", List.of(), List.of(), NOW, null),
                true,
                false));

        assertThat(jobs.findById(newApp.id()).orElseThrow().acceptsRenames()).isTrue();
        assertThat(jobs.findById(oldApp.id()).orElseThrow().acceptsRenames()).isFalse();
    }

    @Test
    void readsTheFirstPageWhenNoCursorIsGiven() {
        InterpretationJob oldest = saveDirect(NOW);
        InterpretationJob middle = saveDirect(NOW.plusSeconds(1));
        InterpretationJob newest = saveDirect(NOW.plusSeconds(2));

        assertThat(idsOf(historyPage(null, 10)))
                .as("커서가 없으면 최신순으로 전부 돌려준다")
                .containsExactly(newest.id(), middle.id(), oldest.id());
    }

    /**
     * 커서는 <b>이미 보여준 마지막 줄</b>이다. 비교가 {@code <=}로 새면 그 줄이 다음 페이지 맨 위에
     * 다시 나오고, {@code <}를 한 칸 건너뛰면 그 아래 한 줄이 영영 안 보인다. 무한 스크롤에서는 둘 다
     * 사용자에게만 보이고 서버 로그에는 아무 흔적이 없다.
     */
    @Test
    void dropsTheJobTheCursorPointsAtAndStartsRightBelowIt() {
        List<UUID> newestFirst = fiveJobsNewestFirst();

        List<InterpretationJob> firstPage = historyPage(null, 2);
        UUID cursor = firstPage.getLast().id();
        List<InterpretationJob> secondPage = historyPage(cursor, 2);

        assertThat(idsOf(firstPage)).containsExactly(newestFirst.get(0), newestFirst.get(1));
        assertThat(idsOf(secondPage))
                .as("커서가 가리킨 줄은 빼고 바로 그 아래부터 잇는다")
                .containsExactly(newestFirst.get(2), newestFirst.get(3));
        assertThat(idsOf(secondPage)).doesNotContain(cursor);
    }

    /**
     * 커서 비교를 <b>DB에 맡긴 근거</b>가 이것이다. {@link UUID#compareTo}는 부호 있는 long 비교라
     * 최상위 비트가 선 uuid를 음수로 보지만, PostgreSQL의 uuid 비교는 바이트 단위 무부호다. 둘이
     * 어긋나는 지점이 정확히 여기이고, UUIDv7의 앞 48비트가 시각이므로 2255년쯤 실제로 이 선을
     * 넘는다 — 그 전에라도 커서 비교를 자바로 옮기면 그 순간 페이지가 뒤집힌다.
     */
    @Test
    void comparesTheCursorAsUnsignedBytesNotAsSignedLongs() {
        UUID belowTheSignBit = UUID.fromString("7fffffff-ffff-7fff-bfff-ffffffffffff");
        UUID aboveTheSignBit = UUID.fromString("80000000-0000-7000-8000-000000000000");
        save(belowTheSignBit, TEXT, InterpretationJobStatus.DONE, 0, NOW);
        save(aboveTheSignBit, TEXT, InterpretationJobStatus.DONE, 0, NOW);

        assertThat(belowTheSignBit.compareTo(aboveTheSignBit))
                .as("자바 비교는 반대로 본다 — 그래서 정렬을 자바로 옮기면 안 된다")
                .isPositive();
        assertThat(idsOf(historyPage(null, 10))).containsExactly(aboveTheSignBit, belowTheSignBit);
        assertThat(idsOf(historyPage(aboveTheSignBit, 10))).containsExactly(belowTheSignBit);
    }

    /**
     * 직접 입력의 출처 목록이 비어 오는 것은 정상이 아니다. 그대로 질의로 내려가면 {@code IN ()}이라
     * SQL 문법부터 깨지고, 부정 조건이 없는 질의가 되면 잡담까지 기록에 오른다. 여는 대신 닫는다.
     */
    @Test
    void closesTheHistoryWhenNoDirectSourceIsNamed() {
        saveDirect(NOW);

        assertThat(jobs.findHistoryPage(userId, List.of(), InterpretationJobStatus.DONE, null, 10))
                .isEmpty();
    }

    /**
     * 기록의 두 규칙이 만나는 자리. 직접 넣은 것은 결과와 무관하게 남고, 메신저에서 자동으로 읽은
     * 것은 <b>그 상태인 것만</b> 남는다. {@code OR}의 어느 쪽이 새도 반대쪽 규칙이 통째로 무너진다 —
     * 새면 남의 잡담이 기록을 덮고, 좁으면 사용자가 분명히 보낸 요청이 사라진다.
     */
    @Test
    void keepsANonDirectJobOnlyInTheGivenStatus() {
        InterpretationJob directPending = saveDirect(NOW);
        InterpretationJob slackDone =
                save(UuidV7.generate(), SLACK, InterpretationJobStatus.DONE, 0, NOW.plusSeconds(1));
        InterpretationJob slackPending =
                save(UuidV7.generate(), SLACK, InterpretationJobStatus.PENDING, 0, NOW.plusSeconds(2));

        assertThat(idsOf(historyPage(null, 10)))
                .containsExactly(slackDone.id(), directPending.id())
                .doesNotContain(slackPending.id());
    }

    /**
     * 목록의 끝. 상한이 남은 줄 수와 <b>정확히 같을 때</b> 다음 페이지를 물으면 빈 목록이어야 한다 —
     * 여기서 한 줄이라도 더 나오면 무한 스크롤이 같은 줄을 영원히 다시 그린다.
     */
    @Test
    void stopsAtTheLimitAndTheNextPageIsEmpty() {
        List<UUID> newestFirst = fiveJobsNewestFirst();

        List<InterpretationJob> wholeList = historyPage(null, 5);

        assertThat(idsOf(wholeList)).containsExactlyElementsOf(newestFirst);
        assertThat(historyPage(wholeList.getLast().id(), 5)).isEmpty();
    }

    /** 남의 커서를 들고 와도 남의 잡은 한 줄도 보이지 않는다. 소유 조건이 커서보다 먼저다. */
    @Test
    void hidesAnotherUsersJobsEvenWhenTheCursorComesFromThem() {
        InterpretationJob mine = saveDirect(NOW);
        UUID stranger = insertUser();
        // 커서가 내 잡보다 뒤여야 "커서 때문이 아니라 소유 때문에 안 보인다"가 증명된다.
        UUID strangerJobId = UuidV7.generate();
        transactions.executeWithoutResult(status -> insertJob(strangerJobId, stranger, NOW.plusSeconds(10)));

        assertThat(idsOf(historyPage(null, 10))).containsExactly(mine.id());
        assertThat(idsOf(historyPage(strangerJobId, 10))).containsExactly(mine.id());
    }

    /**
     * 스윕의 문턱은 <b>strict</b>다. 기준 시각에 정확히 만들어진 잡은 아직 예산을 다 쓴 것이 아니다 —
     * 여기서 등호를 열면 방금 큐에 실린 잡을 스윕이 곧바로 다시 집어 같은 일을 두 번 시킨다.
     */
    @Test
    void dropsAPendingJobCreatedExactlyAtTheSweepBoundary() {
        InterpretationJob before = saveDirect(NOW.minusSeconds(1));
        InterpretationJob onTheLine = saveDirect(NOW);
        InterpretationJob after = saveDirect(NOW.plusSeconds(1));

        assertThat(jobs.findStalePending(NOW, 10))
                .containsExactly(before.id())
                .doesNotContain(onTheLine.id(), after.id());
    }

    /**
     * 실행 중 잡도 같은 문턱이고, 상한에 걸리면 <b>가장 오래 매달린 것부터</b> 가져와야 한다. 최신부터
     * 집으면 제일 오래 멈춰 있는 잡이 매 스윕마다 뒤로 밀려 영원히 구조되지 않는다.
     */
    @Test
    void takesTheOldestRunningJobsFirstAndStopsAtTheBoundary() {
        InterpretationJob oldest = saveDirect(NOW.minusSeconds(60));
        InterpretationJob newer = saveDirect(NOW.minusSeconds(30));
        InterpretationJob onTheLine = saveDirect(NOW.minusSeconds(10));
        jobs.claim(oldest.id(), NOW.minusSeconds(20));
        jobs.claim(newer.id(), NOW.minusSeconds(10));
        jobs.claim(onTheLine.id(), NOW);

        assertThat(jobs.findStaleRunning(NOW, 10))
                .as("기준 시각에 정확히 시작한 잡은 아직 시간을 다 쓰지 않았다")
                .containsExactly(oldest.id(), newer.id());
        assertThat(jobs.findStaleRunning(NOW, 1)).containsExactly(oldest.id());
    }

    /**
     * 재시도 한도는 {@code >=}다. 시도를 <b>정확히 한도만큼</b> 태운 잡은 더 돌릴 기회가 남아 있지
     * 않으므로 여기서 끝나야 한다 — {@code >}로 두면 한도를 한 번 넘겨야 죽어서, 설정한 한도보다 한
     * 번 더 도는 잡이 매번 생긴다.
     */
    @Test
    void failsAJobWhoseAttemptsExactlyReachTheLimit() {
        InterpretationJob oneShort = save(UuidV7.generate(), TEXT, InterpretationJobStatus.PENDING, 2, NOW);
        InterpretationJob atTheLimit =
                save(UuidV7.generate(), TEXT, InterpretationJobStatus.PENDING, 3, NOW.plusSeconds(1));

        assertThat(idsOf(jobs.failExhausted(3, NOW, 10))).containsExactly(atTheLimit.id());
        assertThat(jobs.findById(atTheLimit.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(jobs.findById(oneShort.id()).orElseThrow().status())
                .as("한 번 남은 잡은 건드리지 않는다")
                .isEqualTo(InterpretationJobStatus.PENDING);
    }

    /**
     * 만료도 strict다. 기한에 정확히 걸친 잡은 아직 시간을 다 쓴 것이 아니고, <b>이미 끝난 잡은 기한과
     * 무관하다</b> — 상태 조건이 새면 어제 성공한 해석이 오늘 실패로 뒤집힌다.
     */
    @Test
    void failsAnExpiredJobOnlyWhenItWasCreatedStrictlyBeforeTheDeadline() {
        InterpretationJob expired = saveDirect(NOW.minusSeconds(1));
        InterpretationJob onTheLine = saveDirect(NOW);
        InterpretationJob finished =
                save(UuidV7.generate(), TEXT, InterpretationJobStatus.DONE, 1, NOW.minusSeconds(1));

        assertThat(idsOf(jobs.failExpired(NOW, NOW, 10))).containsExactly(expired.id());
        assertThat(jobs.findById(onTheLine.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(jobs.findById(finished.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.DONE);
    }

    /**
     * 재시도 사슬은 <b>빈손으로 끝난 재시도를 세지 않는다.</b> 아무것도 얻지 못한 시도가 한 번뿐인
     * 기회를 태우면 사용자는 결과도 없고 다시 물어볼 길도 잃는다. 물어볼 잡이 없을 때 여는 질의도
     * 없어야 한다 — {@code IN ()}은 SQL 문법부터 깨진다.
     */
    @Test
    void countsOnlyTheRetriesThatAreStillWorthSomething() {
        InterpretationJob retriedAndFailed = saveDirect(NOW);
        InterpretationJob retriedAndRunning = saveDirect(NOW.plusSeconds(1));
        InterpretationJob retriedAndDone = saveDirect(NOW.plusSeconds(2));
        saveRetryOf(retriedAndFailed, InterpretationJobStatus.FAILED);
        saveRetryOf(retriedAndRunning, InterpretationJobStatus.RUNNING);
        saveRetryOf(retriedAndDone, InterpretationJobStatus.DONE);

        Set<UUID> alreadyRetried = jobs.findAlreadyRetried(
                userId, List.of(retriedAndFailed.id(), retriedAndRunning.id(), retriedAndDone.id()));

        assertThat(alreadyRetried).containsExactlyInAnyOrder(retriedAndRunning.id(), retriedAndDone.id());
        assertThat(jobs.findAlreadyRetried(userId, List.of())).isEmpty();
    }

    private List<UUID> fiveJobsNewestFirst() {
        List<UUID> created = new java.util.ArrayList<>();
        for (int index = 0; index < 5; index++) {
            created.add(saveDirect(NOW.plusSeconds(index)).id());
        }
        return created.reversed();
    }

    private List<InterpretationJob> historyPage(UUID afterId, int limit) {
        return jobs.findHistoryPage(
                userId, InterpretationSource.userSubmittedValues(), InterpretationJobStatus.DONE, afterId, limit);
    }

    private static List<UUID> idsOf(List<InterpretationJob> found) {
        return found.stream().map(InterpretationJob::id).toList();
    }

    private InterpretationJob saveDirect(Instant createdAt) {
        return save(UuidV7.generate(), TEXT, InterpretationJobStatus.PENDING, 0, createdAt);
    }

    private InterpretationJob saveRetryOf(InterpretationJob original, InterpretationJobStatus status) {
        return jobs.save(new InterpretationJob(
                UuidV7.generate(),
                userId,
                TEXT,
                List.of(InterpretationMessage.ofText("다시 해줘", NOW.plusSeconds(10))),
                null,
                original.id(),
                1,
                status,
                1,
                null,
                null,
                null,
                NOW.plusSeconds(10),
                NOW.plusSeconds(10),
                NOW.plusSeconds(10),
                null,
                null,
                InterpretationPurpose.INTERPRET,
                null,
                false,
                false,
                null,
                null));
    }

    /**
     * 보관함이 <b>진짜 DB</b>에서도 세어지는지 본다.
     *
     * <p>한때 이 자리가 파생 질의({@code countByUserIdAndStatus})였다. {@code status} 컬럼은
     * 문자열인데 열거값을 그대로 넘겨서, 컴파일도 통과하고 도메인 테스트도 전부 통과한 채로 실제
     * 요청에서만 터졌다 — 앱이 보관함을 처음 열었을 때 500이 났다. 대역으로는 절대 잡히지 않는
     * 종류라 여기서 붙잡는다.
     */
    @Test
    void countsHeldRequestsAgainstARealDatabase() {
        save(UuidV7.generate(), TEXT, InterpretationJobStatus.HELD, 0, NOW);
        save(UuidV7.generate(), TEXT, InterpretationJobStatus.HELD, 0, NOW.plusSeconds(1));
        save(UuidV7.generate(), TEXT, InterpretationJobStatus.DONE, 0, NOW.plusSeconds(2));

        assertThat(jobs.countHeld(userId)).as("붙잡아 둔 것만 센다").isEqualTo(2);
        assertThat(jobs.countHeld(UUID.randomUUID())).as("남의 보관함은 세지 않는다").isZero();
    }

    /** 목록 쪽도 같은 컬럼을 본다. 세는 것과 싣는 것이 어긋나면 "3건"인데 두 줄만 나온다. */
    @Test
    void listsTheSameHeldRequestsItCounts() {
        save(UuidV7.generate(), TEXT, InterpretationJobStatus.HELD, 0, NOW);
        save(UuidV7.generate(), TEXT, InterpretationJobStatus.DONE, 0, NOW.plusSeconds(1));

        assertThat(jobs.findHeldPage(userId, null, 10)).hasSize((int) jobs.countHeld(userId));
    }

    private InterpretationJob save(
            UUID id, String inputSource, InterpretationJobStatus status, int attempts, Instant createdAt) {
        return jobs.save(new InterpretationJob(
                id,
                userId,
                inputSource,
                List.of(InterpretationMessage.ofText("내일 3시에 회의", createdAt)),
                null,
                null,
                0,
                status,
                attempts,
                null,
                null,
                null,
                createdAt,
                createdAt,
                createdAt,
                null,
                null,
                InterpretationPurpose.INTERPRET,
                null,
                false,
                false,
                null,
                null));
    }

    private void insertJob(UUID id, UUID ownerId, Instant createdAt) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at)
                        VALUES (:id, :userId, 'text', 'PENDING', :createdAt)
                        """)
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .setParameter("createdAt", createdAt.atOffset(java.time.ZoneOffset.UTC))
                .executeUpdate();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretation_job_messages (id, job_id, user_id, seq, text_enc, sent_at)
                        VALUES (:id, :id, :userId, 0, '\\x01'::bytea, :createdAt)
                        """)
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .setParameter("createdAt", createdAt.atOffset(java.time.ZoneOffset.UTC))
                .executeUpdate();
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

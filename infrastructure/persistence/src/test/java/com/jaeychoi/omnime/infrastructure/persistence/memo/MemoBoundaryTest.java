package com.jaeychoi.omnime.infrastructure.persistence.memo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoCursor;
import com.jaeychoi.omnime.domain.memo.MemoRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 메모 저장소가 실제 Postgres에서 지키는 것 — 잠근 글, 쓴 시각 차례의 커서, 동시에 쓴 메모의 개수 한도, 계정과 함께 지워짐.
 * 인메모리 대역으로는 드러나지 않는다. 차례의 id 비교도, 한도의 잠금도 마지막에는 Postgres가 판정한다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 감싸 두면 스레드들이 서로의 쓰기를 보지 못해 경합 자체가 일어나지
 * 않는다. 대신 시험마다 새 사용자를 만들어 서로의 행이 섞이지 않게 한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class MemoBoundaryTest {

    private static final Instant BASE = Instant.parse("2026-09-01T00:00:00Z");
    private static final int CONCURRENT_REQUESTS = 8;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private MemoJpaRepository memoJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private MemoRepository memos;
    private UUID userId;

    @BeforeEach
    void setUp() {
        memos = new JpaMemoRepository(memoJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    @Test
    void roundTripsAMemoWithItsWrittenTime() {
        Memo written = Memo.write(userId, "다음 주 목요일쯤 민지랑 저녁 🍝", Instant.parse("2026-09-28T03:00:00.123456789Z"));

        Memo saved = memos.saveIfWithinLimit(written, 30).orElseThrow();

        assertThat(saved).isEqualTo(written);
        assertThat(memos.findByIdAndUserId(written.id(), userId)).contains(written);
        assertThat(saved.writtenAt()).isEqualTo(Instant.parse("2026-09-28T03:00:00.123456Z"));
    }

    /** 글은 잠긴 채로만 저장된다. 덤프 한 벌에서 메모가 읽히면 안 된다. */
    @Test
    void keepsNoPlainTextInTheRow() {
        Memo memo = memos.saveIfWithinLimit(Memo.write(userId, "산부인과 예약 잡기", BASE), 30)
                .orElseThrow();

        byte[] raw = jdbc.queryForObject("SELECT text_enc FROM memos WHERE id = ?", byte[].class, memo.id());

        assertThat(new String(raw, StandardCharsets.UTF_8)).doesNotContain("산부인과");
    }

    @Test
    void doesNotShowAnotherUsersMemo() {
        Memo memo = save("내 메모", BASE);
        UUID someoneElse = insertUser();

        assertThat(memos.findByIdAndUserId(memo.id(), someoneElse)).isEmpty();
        assertThat(memos.update(memo.id(), someoneElse, "남이 고침", BASE.plusSeconds(1)))
                .isEmpty();
        assertThat(memos.deleteByIdAndUserId(memo.id(), someoneElse)).isFalse();
        assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(memo);
    }

    @Test
    void editsTheTextAndWrittenTimeButNeverResurrectsADeletedMemo() {
        Memo memo = save("목요일", BASE);
        Instant editedAt = BASE.plusSeconds(60);

        assertThat(memos.update(memo.id(), userId, "금요일", editedAt))
                .contains(new Memo(memo.id(), userId, "금요일", editedAt));
        assertThat(memos.deleteByIdAndUserId(memo.id(), userId)).isTrue();

        assertThat(memos.update(memo.id(), userId, "지운 뒤에 온 고침", editedAt.plusSeconds(1)))
                .isEmpty();
        assertThat(memos.countByUserId(userId)).isZero();
    }

    @Test
    void pagesLatestWrittenFirst() {
        List<Memo> written = saveMany(5);

        List<Memo> first = memos.findPage(userId, null, 2);
        List<Memo> second = memos.findPage(userId, MemoCursor.after(first.getLast()), 2);
        List<Memo> third = memos.findPage(userId, MemoCursor.after(second.getLast()), 2);

        assertThat(first).containsExactly(written.get(4), written.get(3));
        assertThat(second).containsExactly(written.get(2), written.get(1));
        assertThat(third).containsExactly(written.get(0));
    }

    /**
     * 넘기는 사이에 메모를 고치면 쓴 시각이 바뀌어 맨 위로 간다. 커서가 값을 들고 있으므로 뒤 페이지는 겹치거나 빠지지 않는다 —
     * 커서가 가리키던 메모 자체를 고쳐도 마찬가지다.
     */
    @Test
    void keepsTheCursorStableWhenMemosAreEditedDuringPaging() {
        List<Memo> written = saveMany(6);
        List<Memo> first = memos.findPage(userId, null, 3);
        MemoCursor cursor = MemoCursor.after(first.getLast());

        memos.update(written.get(5).id(), userId, "맨 위를 고침", BASE.plusSeconds(3600));
        memos.update(first.getLast().id(), userId, "커서 자리를 고침", BASE.plusSeconds(3601));

        assertThat(memos.findPage(userId, cursor, 3)).containsExactly(written.get(2), written.get(1), written.get(0));
        assertThat(memos.findPage(userId, null, 2)).extracting(Memo::text).containsExactly("커서 자리를 고침", "맨 위를 고침");
    }

    /** 같은 시각에 쓴 메모끼리는 id로 가른다. Postgres의 uuid 비교로 한 줄도 흘리지 않는다. */
    @Test
    void walksMemosWrittenAtTheSameInstantWithoutLosingOne() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(save("같은 때 " + i, BASE).id());
        }

        List<UUID> seen = new ArrayList<>();
        MemoCursor cursor = null;
        List<Memo> page;
        do {
            page = memos.findPage(userId, cursor, 2);
            page.forEach(memo -> seen.add(memo.id()));
            cursor = page.isEmpty() ? null : MemoCursor.after(page.getLast());
        } while (!page.isEmpty());

        assertThat(seen).containsExactlyInAnyOrderElementsOf(ids).doesNotHaveDuplicates();
    }

    /** 상한 3에 여덟이 한꺼번에 들어온다. 잠금이 없으면 여덟이 모두 "아직 0장"을 읽어 전부 통과한다. */
    @Test
    void letsExactlyTheLimitThroughWhenMemosArriveTogether() throws Exception {
        int limit = 3;

        List<Optional<Memo>> results =
                allAtOnce(CONCURRENT_REQUESTS, () -> memos.saveIfWithinLimit(Memo.write(userId, "동시에", BASE), limit));

        assertThat(results.stream().filter(Optional::isPresent).count()).isEqualTo(limit);
        assertThat(memos.countByUserId(userId)).isEqualTo(limit);
    }

    /** 한도보다 많이 가진 사람(구독이 끝난 사람)의 메모는 그대로 남는다. 새로 쓰는 것만 막힌다. */
    @Test
    void keepsMemosAboveTheLimitAndOnlyRefusesNewOnes() {
        saveMany(5);

        assertThat(memos.saveIfWithinLimit(Memo.write(userId, "하나 더", BASE), 3)).isEmpty();
        assertThat(memos.countByUserId(userId)).isEqualTo(5);
    }

    /** 고른 메모가 전부 있으면 한꺼번에 빼고 그 사본을 준다. 하나라도 없거나 남의 것이면 아무것도 빼지 않는다. */
    @Test
    void takesAllTheChosenMemosOrNone() {
        List<Memo> written = saveMany(3);
        UUID someoneElse = insertUser();
        Memo foreign = memos.saveIfWithinLimit(Memo.write(someoneElse, "남의 메모", BASE), 30)
                .orElseThrow();

        assertThat(memos.takeAll(List.of(written.get(0).id(), foreign.id()), userId))
                .isEmpty();
        assertThat(memos.takeAll(List.of(written.get(0).id(), UUID.randomUUID()), userId))
                .isEmpty();
        assertThat(memos.countByUserId(userId)).as("하나라도 없으면 아무것도 빼지 않는다").isEqualTo(3);

        assertThat(memos.takeAll(List.of(written.get(0).id(), written.get(2).id()), userId))
                .hasValueSatisfying(
                        taken -> assertThat(taken).containsExactlyInAnyOrder(written.get(0), written.get(2)));
        assertThat(memos.findPage(userId, null, 10)).containsExactly(written.get(1));
        assertThat(memos.countByUserId(someoneElse)).isEqualTo(1);
    }

    /** 두 기기가 같은 메모를 동시에 보낸다. 가져가는 쪽은 하나뿐이다 — 잠금이 없으면 둘 다 "아직 있다"를 읽는다. */
    @Test
    void letsOnlyOneOfConcurrentSendsTakeTheSameMemos() throws Exception {
        List<UUID> ids = saveMany(2).stream().map(Memo::id).toList();

        List<Optional<List<Memo>>> results = allAtOnce(CONCURRENT_REQUESTS, () -> memos.takeAll(ids, userId));

        assertThat(results.stream().filter(Optional::isPresent).count()).isEqualTo(1);
        assertThat(memos.countByUserId(userId)).isZero();
    }

    /** 부르는 쪽의 트랜잭션이 되돌려지면 뺀 메모가 id·글·쓴 시각 그대로 돌아온다. 요청 저장이 실패한 경우가 그것이다. */
    @Test
    void putsTheMemosBackWhenTheCallersTransactionRollsBack() {
        Memo memo = save("내일 민지랑 저녁", BASE);
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        try {
            outer.executeWithoutResult(status -> {
                assertThat(memos.takeAll(List.of(memo.id()), userId)).isPresent();
                throw new IllegalStateException("saving the request failed");
            });
        } catch (IllegalStateException expected) {
            // 요청 저장이 실패한 자리다.
        }

        assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(memo);
    }

    /** 계정이 지워지면 메모도 함께 지워진다. 메모에는 사용자가 적은 계획이 들어 있다. */
    @Test
    void deletesMemosAlongWithTheAccount() {
        saveMany(2);

        jdbc.update("DELETE FROM users WHERE id = ?", userId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM memos WHERE user_id = ?", Long.class, userId))
                .isZero();
    }

    private Memo save(String text, Instant writtenAt) {
        return memos.saveIfWithinLimit(Memo.write(userId, text, writtenAt), Integer.MAX_VALUE)
                .orElseThrow();
    }

    private List<Memo> saveMany(int count) {
        List<Memo> written = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            written.add(save("메모 " + i, BASE.plusSeconds(i)));
        }
        return written;
    }

    /** 모두가 같은 순간에 출발하게 만든다. 하나씩 부르면 앞선 요청이 이미 커밋한 뒤라 경합이 일어나지 않는다. */
    private <T> List<T> allAtOnce(int threads, Callable<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "t" + id);
        return id;
    }
}

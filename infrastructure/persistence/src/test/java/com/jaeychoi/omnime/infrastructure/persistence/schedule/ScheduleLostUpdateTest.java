package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 같은 일정을 동시에 고칠 때 <b>아무것도 조용히 사라지지 않는다</b>는 것.
 *
 * <p>고치기 전에는 유스케이스가 읽고, 고치고, 통째로 저장했다. 두 요청이 각자 읽은 옛 값 위에 각자
 * 쓰면 <b>둘 다 200을 받고도 한쪽의 수정이 없어진다</b> — 사용자는 저장했다는 말을 듣고 화면을
 * 새로고침해서 자기 수정이 사라진 것을 본다. 트랜잭션을 넓히는 것으로는 풀리지 않는다.
 *
 * <p>여기서 세는 방식은 <b>덧붙이기</b>다. 서른 요청이 저마다 제목 끝에 한 글자를 붙이므로, 잃어버린
 * 수정이 하나라도 있으면 마지막 제목이 서른 글자보다 짧다. 어느 요청이 이겼는지에 기대지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 감싸 두면 스레드들이 서로의 커밋을 보지
 * 못해 경합 자체가 일어나지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleLostUpdateTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-07T09:00:00Z");
    private static final int CONCURRENT_EDITS = 30;
    private static final int MAX_RETRIES = 50;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private TransactionTemplate transactions;
    private ScheduleRepository schedules;
    private UUID userId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        userId = insertUser();
    }

    /**
     * 서른 요청이 같은 일정에 한 글자씩 붙인다. 진 요청은 {@link OptimisticLockingFailureException}을
     * 받고 다시 읽어 다시 쓴다 — 앱이 409를 받고 하는 일과 같다. 서른이 모두 남아야 한다.
     */
    @Test
    void keepsEveryConcurrentEdit() throws Exception {
        UUID scheduleId = schedules.save(Schedule.create(userId, newSchedule())).id();

        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_EDITS);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < CONCURRENT_EDITS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return appendOneLetterWithRetries(scheduleId);
                }));
            }
            start.countDown();
            for (Future<Boolean> future : futures) {
                assertThat(future.get(60, TimeUnit.SECONDS))
                        .as("다시 시도해도 끝내 쓰지 못한 요청이 있으면 안 된다")
                        .isTrue();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(schedules.findByIdAndUserId(scheduleId, userId).orElseThrow().title())
                .as("한 글자라도 모자라면 그만큼의 수정이 조용히 사라진 것이다")
                .hasSize("제목".length() + CONCURRENT_EDITS);
    }

    /**
     * 고칠 때마다 {@code updated_at}이 올라간다. "그거·방금 고친 일정"을 가리키는 요청이 이 값으로 최근 일정을 고른다 —
     * 올라가지 않으면 만든 뒤 고친 일정은 영영 "최근"이 되지 못한다.
     */
    @Test
    void stampsWhenTheScheduleWasLastEdited() {
        UUID scheduleId = schedules.save(Schedule.create(userId, newSchedule())).id();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("UPDATE schedules SET updated_at = '2000-01-01T00:00:00Z' WHERE id = :id")
                .setParameter("id", scheduleId)
                .executeUpdate());

        schedules.update(scheduleId, userId, current -> current.applying(titled("고친 제목")));

        OffsetDateTime stamped = transactions.execute(status -> (OffsetDateTime) entityManager
                .createNativeQuery("SELECT updated_at FROM schedules WHERE id = :id", OffsetDateTime.class)
                .setParameter("id", scheduleId)
                .getSingleResult());
        assertThat(stamped).isAfter(OffsetDateTime.parse("2026-01-01T00:00:00Z"));
    }

    /** 진 요청이 다시 읽어 다시 쓰는 것. 앱이 409를 받고 하는 일을 그대로 흉내낸다. */
    private boolean appendOneLetterWithRetries(UUID scheduleId) {
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                schedules.update(scheduleId, userId, current -> current.applying(titled(current.title() + "가")));
                return true;
            } catch (OptimisticLockingFailureException lost) {
                Thread.yield();
            }
        }
        return false;
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(title, null, null, null, null, null, null, null, null);
    }

    private static NewSchedule newSchedule() {
        return new NewSchedule(
                "제목",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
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

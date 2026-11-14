package com.jaeychoi.omnime.infrastructure.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.notification.ActiveUserChecker;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushRetryPolicy;
import com.jaeychoi.omnime.domain.notification.PushSenderBlocks;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 다시 보내기(at-least-once)를 진짜 Postgres와 진짜 발송 기록으로 끝까지 본다 — 응답 시간 초과 뒤 다시 보내기, 커밋 직후 서버가 죽음,
 * 여러 대가 함께 다시 보내기. 막는 장치(기본키·{@code FOR UPDATE SKIP LOCKED}·맡음·시도 번호)가 모두 데이터베이스에 있어, 서버 여러 대는
 * 저마다 자기 커넥션을 쓰는 스레드로 흉내 낸다.
 *
 * <p>모든 시험이 트랜잭션 밖에서 돈다 — 확인하려는 것이 커밋과 여러 커넥션 사이의 일이다. 만든 사용자는 끝나면 지운다(기록도 함께 지워진다).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PushRetryFlowTest {

    private static final Instant T0 = Instant.parse("2026-11-14T03:00:00Z");
    private static final NotificationKey KEY = NotificationKey.rosterRequestsDue(
            UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"), UUID.randomUUID());

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<UUID> users = new ArrayList<>();
    private final Ticking clock = new Ticking(T0);
    private JdbcPushDeliveryLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new JdbcPushDeliveryLedger(jdbc, ProdShapeWorld.testCipher(), new ObjectMapper());
    }

    @AfterEach
    void cleanUp() {
        users.forEach(user -> jdbc.update("DELETE FROM users WHERE id = ?", user));
    }

    /**
     * APNs가 답을 주지 않아 응답 시간 초과(다시 보낼 실패)로 끝난 알림이 다음 시도에서 한 번 닿고 보냄으로 닫힌다. 예전에는 여기서 끝이었다 —
     * 기록은 남고 아무도 다시 보내지 않았다.
     */
    @Test
    void aTimedOutPushIsDeliveredOnceByTheNextRetry() {
        UUID user = user();
        Counting gateway = new Counting(1);
        SendPushNotification send = sender(gateway, Runnable::run);

        send.send(user, NotificationCategory.TEAM, KEY, notice());
        assertThat(statusOf(user)).isEqualTo("CLAIMED");

        clock.advance(Duration.ofSeconds(30));
        assertThat(send.retryDue(10)).isOne();
        clock.advance(Duration.ofMinutes(30));
        assertThat(send.retryDue(10)).isZero();

        assertThat(gateway.delivered(user)).isOne();
        assertThat(gateway.calls(user)).as("시간 초과 한 번 + 닿은 한 번").isEqualTo(2);
        assertThat(statusOf(user)).isEqualTo("SENT");
    }

    /**
     * 작업 행의 "알렸음"과 발송 기록이 한 트랜잭션으로 커밋된 직후, 보내기 전에 서버가 죽는다(커밋 뒤 일이 돌지 않음). 다른 서버의 다시 보내기가
     * 맡음이 풀린 뒤 한 번 보낸다.
     */
    @Test
    void aServerDyingRightAfterCommitStillGetsThePushOutOnce() {
        UUID user = user();
        Counting gateway = new Counting(0);
        AfterCommit diesBeforeRunning = action -> {};
        SendPushNotification dying = sender(gateway, diesBeforeRunning);
        UUID job = UUID.randomUUID();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbc.update("UPDATE users SET nickname = ? WHERE id = ?", "알렸음-" + job, user);
            dying.send(user, NotificationCategory.TEAM, KEY, notice());
        });
        assertThat(gateway.calls(user)).isZero();

        SendPushNotification survivor = sender(gateway, Runnable::run);
        assertThat(survivor.retryDue(10)).as("맡음 안에서는 기다린다").isZero();
        clock.advance(PushRetryPolicy.DEFAULT.lease());
        assertThat(survivor.retryDue(10)).isOne();
        clock.advance(Duration.ofHours(2));
        survivor.retryDue(10);

        assertThat(gateway.delivered(user)).isOne();
        assertThat(statusOf(user)).isEqualTo("SENT");
    }

    /**
     * 트랜잭션 안에서 부르면 커밋 뒤 콜백에서 보내고 결과를 적는다. 스프링은 커밋 뒤 콜백의 데이터 접근이 끝난 트랜잭션에 묶여 커밋되지
     * 않을 수 있다고 경고한다 — 여기서 "보냄"이 남지 않으면 맡음이 풀린 뒤 다시 보내는 작업이 한 번 더 보낸다. 스프링 동기화에 그대로
     * 걸어(운영의 {@code SpringAfterCommit}과 같은 방식) 다른 커넥션에서 보냄으로 보이는지 본다.
     */
    @Test
    void theOutcomeWrittenAfterCommitIsDurable() {
        UUID user = user();
        Counting gateway = new Counting(0);
        SendPushNotification send = sender(gateway, action -> {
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
        });

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> send.send(user, NotificationCategory.TEAM, KEY, notice()));
        assertThat(gateway.delivered(user)).isOne();
        assertThat(statusOf(user)).isEqualTo("SENT");

        clock.advance(Duration.ofMinutes(10));
        assertThat(sender(gateway, Runnable::run).retryDue(10)).isZero();
        assertThat(gateway.calls(user)).isOne();
    }

    /** 일이 되돌아가면 발송 기록도 함께 사라진다 — 일어나지 않은 일의 알림은 다시 보내지도 않는다. */
    @Test
    void aRolledBackJobLeavesNoPushBehind() {
        UUID user = user();
        Counting gateway = new Counting(0);
        List<Runnable> afterCommit = new ArrayList<>();
        SendPushNotification send = sender(gateway, afterCommit::add);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            send.send(user, NotificationCategory.TEAM, KEY, notice());
            status.setRollbackOnly();
        });
        clock.advance(Duration.ofMinutes(5));
        send.retryDue(10);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_deliveries WHERE user_id = ?", Long.class, user))
                .isZero();
        assertThat(gateway.calls(user)).isZero();
    }

    /**
     * 여러 대가 같은 순간에 다시 보내기를 돌려도 한 사람에게 한 번이다 — 분산 락 없이 발송 기록의 한 문장이 막는다. 게이트웨이가 느려도
     * (맡음 안이면) 겹치지 않는다.
     */
    @Test
    void manyServersRetryingAtOnceSendEachPushOnce() throws Exception {
        int people = 30;
        int servers = 8;
        Counting gateway = new Counting(0, Duration.ofMillis(20));
        List<UUID> due = new ArrayList<>();
        for (int index = 0; index < people; index++) {
            UUID user = user();
            due.add(user);
            sender(gateway, action -> {}).send(user, NotificationCategory.TEAM, KEY, notice());
        }
        clock.advance(PushRetryPolicy.DEFAULT.lease());

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger retried = new AtomicInteger();
        try (ExecutorService pool = Executors.newFixedThreadPool(servers)) {
            List<Future<?>> runs = new ArrayList<>();
            for (int server = 0; server < servers; server++) {
                SendPushNotification instance = sender(gateway, Runnable::run);
                runs.add(pool.submit(() -> {
                    start.await();
                    retried.addAndGet(instance.retryDue(people));
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> run : runs) {
                run.get();
            }
        }

        assertThat(retried.get()).as("맡은 줄 수의 합이 사람 수와 같다 — 크면 두 번 맡은 것").isEqualTo(people);
        due.forEach(user -> assertThat(gateway.calls(user)).as("사람마다 한 번").isOne());
        due.forEach(user -> assertThat(statusOf(user)).isEqualTo("SENT"));
    }

    private SendPushNotification sender(PushGateway gateway, AfterCommit afterCommit) {
        return new SendPushNotification(
                new Everyone(),
                (user, category) -> true,
                ledger,
                gateway,
                PushSenderBlocks.NONE,
                PushRetryPolicy.DEFAULT,
                afterCommit,
                clock);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)", id, "재영-" + id, "Asia/Seoul");
        users.add(id);
        return id;
    }

    private String statusOf(UUID user) {
        return jdbc.queryForObject("SELECT status FROM push_deliveries WHERE user_id = ?", String.class, user);
    }

    private static PushNotification notice() {
        return new PushNotification("카페팀", "12월 근무표 신청이 내일 마감돼요", Map.of("type", "roster_requests"));
    }

    /** 사람마다 처음 {@code timeouts}번은 응답 시간 초과(다시 보낼 실패)로 답하고, 그 뒤로는 받는다. */
    private static final class Counting implements PushGateway {

        private final int timeouts;
        private final Duration latency;
        private final Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();
        private final Map<UUID, AtomicInteger> delivered = new ConcurrentHashMap<>();

        Counting(int timeouts) {
            this(timeouts, Duration.ZERO);
        }

        Counting(int timeouts, Duration latency) {
            this.timeouts = timeouts;
            this.latency = latency;
        }

        @Override
        public PushDelivery send(UUID userId, PushNotification notification) {
            int call = calls.computeIfAbsent(userId, id -> new AtomicInteger()).incrementAndGet();
            try {
                Thread.sleep(latency);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (call <= timeouts) {
                return new PushDelivery(1, 0, 1);
            }
            delivered.computeIfAbsent(userId, id -> new AtomicInteger()).incrementAndGet();
            return new PushDelivery(1, 1);
        }

        int calls(UUID user) {
            return calls.getOrDefault(user, new AtomicInteger()).get();
        }

        int delivered(UUID user) {
            return delivered.getOrDefault(user, new AtomicInteger()).get();
        }
    }

    private static final class Everyone implements ActiveUserChecker {

        @Override
        public boolean isActive(UUID userId) {
            return true;
        }

        @Override
        public void requireActive(UUID userId) {}

        @Override
        public boolean existsEvenIfSuspended(UUID userId) {
            return true;
        }
    }

    private static final class Ticking extends Clock {

        private volatile Instant now;

        Ticking(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

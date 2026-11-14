package com.jaeychoi.omnime.infrastructure.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PendingPush;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 중복 발송을 실제로 막는 것은 이 표의 기본키다. 인메모리 더블은 "같은 것을 두 번 주지 않는다"는
 * 약속을 흉내 낼 뿐, <b>같은 순간에 들어온 둘 중 하나만 통과시키는 일</b>은 Postgres가 한다 —
 * 서버를 여러 대로 늘렸을 때 기대는 것이 정확히 그 성질이라 진짜 DB에 걸어야 확인된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class PushDeliveryLedgerBoundaryTest {

    private static final NotificationKey KEY =
            NotificationKey.eventReminder(UUID.randomUUID(), Instant.parse("2026-09-10T15:00:00Z"), 10);
    private static final NotificationKey ANOTHER_OCCURRENCE =
            NotificationKey.eventReminder(UUID.randomUUID(), Instant.parse("2026-09-11T15:00:00Z"), 10);
    private static final Instant SENT_AT = Instant.parse("2026-09-10T14:50:00Z");
    private static final Instant LEASE_UNTIL = SENT_AT.plusSeconds(120);
    private static final Instant EXPIRES_AT = SENT_AT.plusSeconds(3600);
    private static final int MAX_ATTEMPTS = 6;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private PushDeliveryLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new JdbcPushDeliveryLedger(jdbc, ProdShapeWorld.testCipher(), new ObjectMapper());
    }

    @Test
    void handsTheTicketToTheFirstAskerOnly() {
        UUID userId = insertUser();

        assertThat(claim(userId, KEY)).isTrue();
        assertThat(claim(userId, KEY)).isFalse();
        assertThat(ledger.claim(pending(userId, KEY), SENT_AT.plusSeconds(600), LEASE_UNTIL, EXPIRES_AT))
                .isFalse();
    }

    /**
     * 서버를 여러 대로 늘리면 같은 회차를 함께 들 수 있다. 잠금은 장애 조치·수명 초과·재시도로 새므로,
     * 같은 순간에 들어온 여럿 중 <b>정확히 하나만</b> 통과하는 성질이 마지막 방어선이다.
     *
     * <p><b>이 테스트만 트랜잭션 밖에서 돈다.</b> 다른 테스트처럼 감싸면 준비한 사용자 행이 커밋되지
     * 않아 다른 스레드의 커넥션에서 보이지 않는다 — 확인하려던 것이 정확히 여러 커넥션 사이의 일이라 그 밖에서 돌아야 한다.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void letsExactlyOneThroughWhenManyAskAtOnce() throws Exception {
        UUID userId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)", userId, "재영-" + userId, "Asia/Seoul");

        int askers = 16;
        try (ExecutorService pool = Executors.newFixedThreadPool(askers)) {
            var attempts = IntStream.range(0, askers)
                    .<Callable<Boolean>>mapToObj(index -> () -> claim(userId, KEY))
                    .toList();

            long claimed = pool.invokeAll(attempts).stream()
                    .filter(future -> {
                        try {
                            return future.get();
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .count();

            assertThat(claimed).isEqualTo(1);
        } finally {
            // 커밋된 행이라 테스트가 끝나도 남는다. 만든 쪽이 치운다.
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    /** 회차마다 키가 달라야 매일 반복하는 일정의 내일 것이 정상적으로 나간다. */
    @Test
    void treatsAnotherOccurrenceAsAnotherNotification() {
        UUID userId = insertUser();
        claim(userId, KEY);

        assertThat(claim(userId, ANOTHER_OCCURRENCE)).isTrue();
    }

    /** 같은 알림이라도 사람이 다르면 각자 받는다. 표는 사용자별로 끊긴다. */
    @Test
    void keepsTicketsSeparatePerUser() {
        UUID userId = insertUser();
        claim(userId, KEY);

        assertThat(claim(insertUser(), KEY)).isTrue();
    }

    /**
     * 사용자 행이 없으면 외래키로 터지지 않고 {@code false}다. 표는 부르는 쪽 트랜잭션 안에서 끊기므로, 터지면 Postgres가 그 트랜잭션을
     * 통째로 망가뜨려 알림 한 통 때문에 일 자체가 되돌아간다. 같은 트랜잭션의 다음 문장이 멀쩡히 도는지까지 본다.
     */
    @Test
    void refusesAMissingUserWithoutBreakingTheCallersTransaction() {
        assertThat(claim(UUID.randomUUID(), KEY)).isFalse();

        assertThat(claim(insertUser(), KEY)).as("같은 트랜잭션이 계속 쓸 수 있다").isTrue();
    }

    /** 다시 보낼 알림 내용은 잠가서 둔다 — 일정 이름·모임 이름은 사람이 쓴 글이다. 맡을 때 그대로 풀려 나온다. */
    @Test
    void sealsThePayloadAndHandsItBackIntactWhenTaken() {
        UUID userId = insertUser();
        UUID actor = UUID.randomUUID();
        PushNotification notification = new PushNotification(
                "비밀 모임", null, Map.of("type", "team_member_joined", "teamId", "t-1"), "SHIFT_OVERTIME_ASK");
        ledger.claim(
                new PendingPush(userId, KEY, NotificationCategory.TEAM, notification, actor, true, 0),
                SENT_AT,
                SENT_AT,
                EXPIRES_AT);

        byte[] stored =
                jdbc.queryForObject("SELECT payload_enc FROM push_deliveries WHERE user_id = ?", byte[].class, userId);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("비밀 모임");

        Optional<PendingPush> taken = ledger.takeDue(SENT_AT.plusSeconds(1), LEASE_UNTIL, MAX_ATTEMPTS);

        assertThat(taken).hasValueSatisfying(push -> {
            assertThat(push.notification()).isEqualTo(notification);
            assertThat(push.category()).isEqualTo(NotificationCategory.TEAM);
            assertThat(push.actor()).isEqualTo(actor);
            assertThat(push.evenIfSuspended()).isTrue();
            assertThat(push.attempt()).as("시도 0번을 맡았으니 1번째 시도").isEqualTo(1);
        });
    }

    /** 맡는 순간 다음 시도 시각이 맡음 끝으로 밀려, 같은 줄을 곧바로 다시 맡지 못한다. */
    @Test
    void takingADueRowPushesItOutOfReachUntilTheLeaseEnds() {
        UUID userId = insertUser();
        ledger.claim(pending(userId, KEY), SENT_AT, SENT_AT, EXPIRES_AT);
        Instant now = SENT_AT.plusSeconds(1);

        assertThat(ledger.takeDue(now, now.plusSeconds(120), MAX_ATTEMPTS)).isPresent();
        assertThat(ledger.takeDue(now, now.plusSeconds(120), MAX_ATTEMPTS)).isEmpty();
        assertThat(ledger.takeDue(now.plusSeconds(121), now.plusSeconds(241), MAX_ATTEMPTS))
                .as("결과를 적지 못하고 죽으면 맡음 뒤에 다시 맡는다")
                .hasValueSatisfying(push -> assertThat(push.attempt()).isEqualTo(2));
    }

    /** 다시 보낼 차례 전·만료 뒤·시도를 다 한 줄은 맡지 않는다. */
    @Test
    void takesOnlyRowsThatAreDueUnexpiredAndNotExhausted() {
        UUID notYet = insertUser();
        UUID expired = insertUser();
        UUID exhausted = insertUser();
        ledger.claim(pending(notYet, KEY), SENT_AT, SENT_AT.plusSeconds(60), EXPIRES_AT);
        ledger.claim(pending(expired, KEY), SENT_AT, SENT_AT, SENT_AT.plusSeconds(1));
        ledger.claim(pending(exhausted, KEY), SENT_AT, SENT_AT, EXPIRES_AT);
        jdbc.update("UPDATE push_deliveries SET attempts = ? WHERE user_id = ?", MAX_ATTEMPTS, exhausted);

        assertThat(ledger.takeDue(SENT_AT.plusSeconds(30), LEASE_UNTIL, MAX_ATTEMPTS))
                .isEmpty();
        assertThat(ledger.giveUpDue(SENT_AT.plusSeconds(30), MAX_ATTEMPTS))
                .as("만료된 줄과 시도를 다 한 줄은 실패로 닫는다")
                .isEqualTo(2);
        assertThat(statusOf(expired)).isEqualTo("FAILED");
        assertThat(statusOf(exhausted)).isEqualTo("FAILED");
        assertThat(statusOf(notYet)).isEqualTo("CLAIMED");
    }

    /** 첫 시도는 한 번만 맡는다 — 커밋 뒤 보내기와 다시 보내는 작업이 겹쳐도 하나만 통과한다. */
    @Test
    void theFirstAttemptIsTakenOnce() {
        UUID userId = insertUser();
        claim(userId, KEY);

        assertThat(ledger.takeFirst(userId, KEY, LEASE_UNTIL)).isTrue();
        assertThat(ledger.takeFirst(userId, KEY, LEASE_UNTIL)).isFalse();
    }

    /** 보냈으면 닫고 내용을 지운다. 늦게 온 옛 시도의 결과는 새 시도를 덮지 못한다(시도 번호 울타리). */
    @Test
    void recordsTheOutcomeOnlyForTheAttemptThatHoldsTheRow() {
        UUID userId = insertUser();
        ledger.claim(pending(userId, KEY), SENT_AT, SENT_AT, EXPIRES_AT);
        ledger.takeDue(SENT_AT.plusSeconds(1), SENT_AT.plusSeconds(2), MAX_ATTEMPTS);
        ledger.takeDue(SENT_AT.plusSeconds(3), LEASE_UNTIL, MAX_ATTEMPTS);

        ledger.markFailed(userId, KEY, 1, SENT_AT.plusSeconds(4));
        assertThat(statusOf(userId)).as("시도 1번은 이미 다른 서버에 넘어갔다").isEqualTo("CLAIMED");

        ledger.markSent(userId, KEY, 2, SENT_AT.plusSeconds(5));
        assertThat(statusOf(userId)).isEqualTo("SENT");
        assertThat(jdbc.queryForObject(
                        "SELECT payload_enc IS NULL FROM push_deliveries WHERE user_id = ?", Boolean.class, userId))
                .as("끝난 줄에는 알림 내용을 남기지 않는다")
                .isTrue();
    }

    /** 지우지 않으면 이 표만 영원히 자란다. 끝난 줄은 지우고, 지운 뒤에는 같은 키를 다시 끊을 수 있다. */
    @Test
    void forgetsFinishedTicketsOlderThanTheThreshold() {
        UUID userId = insertUser();
        claim(userId, KEY);
        ledger.takeFirst(userId, KEY, LEASE_UNTIL);
        ledger.markSent(userId, KEY, 1, SENT_AT);

        ledger.forgetFinishedBefore(SENT_AT.plusSeconds(1));

        assertThat(ledger.claim(pending(userId, KEY), SENT_AT.plusSeconds(2), LEASE_UNTIL, EXPIRES_AT))
                .isTrue();
    }

    /** 아직 다시 보낼 차례를 기다리는 줄은 오래돼도 만료 전이면 지우지 않는다. */
    @Test
    void keepsTicketsStillWaitingToBeRetried() {
        UUID userId = insertUser();
        claim(userId, KEY);

        ledger.forgetFinishedBefore(SENT_AT.plusSeconds(1));

        assertThat(countTickets()).isOne();
    }

    @Test
    void keepsTicketsNewerThanTheThreshold() {
        UUID userId = insertUser();
        claim(userId, KEY);
        ledger.takeFirst(userId, KEY, LEASE_UNTIL);
        ledger.markSent(userId, KEY, 1, SENT_AT);

        ledger.forgetFinishedBefore(SENT_AT.minusSeconds(1));

        assertThat(claim(userId, KEY)).isFalse();
    }

    /**
     * 배포 중 옛 서버가 잠깐 함께 돌아도 옛 쓰기가 깨지지 않는다 — 옛 서버의 줄은 옛 뜻 그대로 "보낸 것"이고, 새 서버의 같은 열쇠를 막는다.
     */
    @Test
    void anOldServersWriteStillWorksAndCountsAsSent() {
        UUID userId = insertUser();
        jdbc.update(
                "INSERT INTO push_deliveries (user_id, notification_key, sent_at) VALUES (?, ?, ?)",
                userId,
                KEY.value(),
                java.sql.Timestamp.from(SENT_AT));

        assertThat(statusOf(userId)).isEqualTo("SENT");
        assertThat(claim(userId, KEY)).isFalse();
        assertThat(ledger.takeDue(SENT_AT.plusSeconds(10), LEASE_UNTIL, MAX_ATTEMPTS))
                .isEmpty();
    }

    /** 탈퇴한 사람의 표가 남아 있을 이유가 없다. 참조가 끊기면 행도 함께 사라진다. */
    @Test
    void goesAwayWithTheUser() {
        UUID userId = insertUser();
        claim(userId, KEY);

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();
        entityManager.flush();

        assertThat(countTickets()).isZero();
    }

    private boolean claim(UUID userId, NotificationKey key) {
        return ledger.claim(pending(userId, key), SENT_AT, LEASE_UNTIL, EXPIRES_AT);
    }

    private static PendingPush pending(UUID userId, NotificationKey key) {
        return new PendingPush(userId, key, NotificationCategory.TEAM, PushNotification.of("모임", "알림"), null, false, 0);
    }

    private String statusOf(UUID userId) {
        return jdbc.queryForObject("SELECT status FROM push_deliveries WHERE user_id = ?", String.class, userId);
    }

    private long countTickets() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM push_deliveries", Long.class);
        return count == null ? 0 : count;
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        entityManager.flush();
        return id;
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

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

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private PushDeliveryLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new JdbcPushDeliveryLedger(jdbc);
    }

    @Test
    void handsTheTicketToTheFirstAskerOnly() {
        UUID userId = insertUser();

        assertThat(ledger.claim(userId, KEY, SENT_AT)).isTrue();
        assertThat(ledger.claim(userId, KEY, SENT_AT)).isFalse();
        assertThat(ledger.claim(userId, KEY, SENT_AT.plusSeconds(600))).isFalse();
    }

    /**
     * 서버를 여러 대로 늘리면 같은 회차를 함께 들 수 있다. 잠금은 장애 조치·수명 초과·재시도로 새므로,
     * 같은 순간에 들어온 여럿 중 <b>정확히 하나만</b> 통과하는 성질이 마지막 방어선이다.
     *
     * <p><b>이 테스트만 트랜잭션 밖에서 돈다.</b> 다른 테스트처럼 감싸면 준비한 사용자 행이 커밋되지
     * 않아 다른 스레드의 커넥션에서 보이지 않고, 전부 외래키에서 막혀 "하나만 통과"가 아니라 "아무도
     * 통과 못 함"이 된다 — 확인하려던 것이 정확히 여러 커넥션 사이의 일이라 그 밖에서 돌아야 한다.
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
                    .<Callable<Boolean>>mapToObj(index -> () -> ledger.claim(userId, KEY, SENT_AT))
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
        ledger.claim(userId, KEY, SENT_AT);

        assertThat(ledger.claim(userId, ANOTHER_OCCURRENCE, SENT_AT)).isTrue();
    }

    /** 같은 알림이라도 사람이 다르면 각자 받는다. 표는 사용자별로 끊긴다. */
    @Test
    void keepsTicketsSeparatePerUser() {
        UUID userId = insertUser();
        ledger.claim(userId, KEY, SENT_AT);

        assertThat(ledger.claim(insertUser(), KEY, SENT_AT)).isTrue();
    }

    /** 지우지 않으면 이 표만 영원히 자란다. 지운 뒤에는 같은 키를 다시 끊을 수 있어야 한다. */
    @Test
    void forgetsTicketsOlderThanTheThreshold() {
        UUID userId = insertUser();
        ledger.claim(userId, KEY, SENT_AT);

        ledger.forgetSentBefore(SENT_AT.plusSeconds(1));

        assertThat(ledger.claim(userId, KEY, SENT_AT.plusSeconds(2))).isTrue();
    }

    @Test
    void keepsTicketsNewerThanTheThreshold() {
        UUID userId = insertUser();
        ledger.claim(userId, KEY, SENT_AT);

        ledger.forgetSentBefore(SENT_AT.minusSeconds(1));

        assertThat(ledger.claim(userId, KEY, SENT_AT)).isFalse();
    }

    /** 탈퇴한 사람의 표가 남아 있을 이유가 없다. 참조가 끊기면 행도 함께 사라진다. */
    @Test
    void goesAwayWithTheUser() {
        UUID userId = insertUser();
        ledger.claim(userId, KEY, SENT_AT);

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();
        entityManager.flush();

        assertThat(countTickets()).isZero();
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

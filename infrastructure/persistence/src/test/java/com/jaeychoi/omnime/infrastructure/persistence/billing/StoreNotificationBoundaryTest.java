package com.jaeychoi.omnime.infrastructure.persistence.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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

import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationRecord;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 알림 이력과 구독 상태를 실제 스키마에 건다. "한 번만"과 "더 새것만"이 SQL 한 문장에 들어 있어 Postgres에서만
 * 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class StoreNotificationBoundaryTest {

    private static final Instant EARLY = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant LATE = Instant.parse("2026-09-02T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcStoreNotificationLog notifications;
    private JdbcSubscriptionStateRepository subscriptions;

    @BeforeEach
    void setUp() {
        notifications = new JdbcStoreNotificationLog(jdbc);
        subscriptions = new JdbcSubscriptionStateRepository(jdbc);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM store_notifications");
        jdbc.update("DELETE FROM store_subscription_states");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void takesEachNotificationOnlyOnceAndFillsInTheOutcome() {
        UUID userId = newUser();

        assertThat(notifications.recordIfNew(record("n-1"))).isTrue();
        assertThat(notifications.recordIfNew(record("n-1"))).isFalse();
        notifications.complete("n-1", userId, "APPLIED");

        assertThat(notifications.findByUserId(userId, 10)).singleElement().satisfies(saved -> {
            assertThat(saved.type()).isEqualTo("DID_RENEW");
            assertThat(saved.outcome()).isEqualTo("APPLIED");
            assertThat(saved.environment()).isEqualTo(StoreEnvironment.SANDBOX);
        });
    }

    /** 주인 계정이 지워졌어도 이력은 남기고 주인만 비운다. */
    @Test
    void keepsTheRecordWithoutAnOwnerThatNoLongerExists() {
        notifications.recordIfNew(record("n-1"));

        notifications.complete("n-1", UUID.randomUUID(), "UNOWNED");

        assertThat(jdbc.queryForObject(
                        "SELECT outcome FROM store_notifications WHERE notification_id = 'n-1'", String.class))
                .isEqualTo("UNOWNED");
    }

    /** 늦게 온 옛 소식이 새 상태를 덮지 않는다. */
    @Test
    void keepsTheNewerSubscriptionState() {
        UUID userId = newUser();
        subscriptions.save(new SubscriptionState("o-1", userId, false, null, LATE));

        subscriptions.save(new SubscriptionState("o-1", userId, true, LATE, EARLY));

        SubscriptionState state = subscriptions.find("o-1").orElseThrow();
        assertThat(state.autoRenew()).as("해지 예정이 그대로다").isFalse();
        assertThat(state.gracePeriodExpiresAt()).isNull();
        assertThat(subscriptions.findAllByUserId(userId)).hasSize(1);
    }

    private StoreNotificationRecord record(String id) {
        return new StoreNotificationRecord(
                id, "DID_RENEW", null, StoreEnvironment.SANDBOX, "o-1", null, null, EARLY, LATE);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "sub-" + id.toString().substring(0, 8));
        return id;
    }
}

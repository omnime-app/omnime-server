package com.jaeychoi.omnime.infrastructure.persistence.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 받은 거래를 실제 스키마에 건다. "같은 거래는 한 행"이 유일 키와 {@code ON CONFLICT}에 걸려 있어
 * Postgres에서만 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class StorePurchaseRepositoryBoundaryTest {

    private static final Instant BOUGHT = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant ENDS = Instant.parse("2026-10-01T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcStorePurchaseRepository purchases;

    @BeforeEach
    void setUp() {
        purchases = new JdbcStorePurchaseRepository(jdbc);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM store_purchases");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void readsBackWhatItWrote() {
        UUID userId = newUser();

        StorePurchase saved =
                purchases.save(purchase(userId, "t-1", ENDS, null)).orElseThrow();

        assertThat(saved.userId()).isEqualTo(userId);
        assertThat(saved.entitlement()).isEqualTo(Entitlement.PLUS);
        assertThat(saved.environment()).isEqualTo(StoreEnvironment.SANDBOX);
        assertThat(saved.expiresAt()).isEqualTo(ENDS);
        assertThat(saved.revokedAt()).isNull();
        assertThat(purchases.findAllByUserId(userId)).hasSize(1);
        assertThat(purchases.findOwnerOfOriginalTransaction("original-t-1")).contains(userId);
    }

    /** 같은 거래가 다시 오면 한 행이 그대로 남고, 거둔 시각처럼 바뀔 수 있는 것만 바뀐다. */
    @Test
    void keepsOneRowPerTransactionAndTakesOnlyTheChangingFields() {
        UUID userId = newUser();
        StorePurchase first =
                purchases.save(purchase(userId, "t-1", ENDS, null)).orElseThrow();

        Instant revoked = Instant.parse("2026-09-05T00:00:00Z");
        StorePurchase again =
                purchases.save(purchase(userId, "t-1", ENDS, revoked)).orElseThrow();

        assertThat(again.id()).as("처음 쓴 행이 그대로다").isEqualTo(first.id());
        assertThat(again.revokedAt()).isEqualTo(revoked);
        assertThat(purchases.findAllByUserId(userId)).hasSize(1);
    }

    /** 탈퇴해 지워진 계정의 구독 알림이 와도 외래 키에 부딪혀 실패하지 않는다. 쓰지 않을 뿐이다. */
    @Test
    void writesNothingForAnAccountThatNoLongerExists() {
        assertThat(purchases.save(purchase(UUID.randomUUID(), "t-gone", ENDS, null)))
                .isEmpty();
        assertThat(purchases.findByTransactionId("t-gone")).isEmpty();
    }

    @Test
    void refusesAnEntitlementItDoesNotKnow() {
        UUID userId = newUser();

        assertThatThrownBy(() -> jdbc.update(
                        """
                        INSERT INTO store_purchases (id, user_id, transaction_id, original_transaction_id, product_id,
                          entitlement, environment, purchased_at, recorded_at, updated_at)
                        VALUES (?, ?, 't-x', 't-x', 'p', 'GOLD', 'PRODUCTION', now(), now(), now())
                        """,
                        UUID.randomUUID(),
                        userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private StorePurchase purchase(UUID userId, String transactionId, Instant expiresAt, Instant revokedAt) {
        return new StorePurchase(
                UUID.randomUUID(),
                userId,
                transactionId,
                "original-" + transactionId,
                "app.omnime.plus.monthly",
                Entitlement.PLUS,
                StoreEnvironment.SANDBOX,
                BOUGHT,
                expiresAt,
                revokedAt,
                true,
                BOUGHT,
                BOUGHT);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "buyer-" + id.toString().substring(0, 8));
        return id;
    }
}

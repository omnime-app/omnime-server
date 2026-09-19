package com.jaeychoi.omnime.infrastructure.persistence.billing;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 받은 거래. 쓰기는 거래 ID 하나에 한 행 — 같은 거래가 다시 오면 <b>바뀔 수 있는 것만</b>(끝나는 시각, 거둔
 * 시각) 덮는다. 누구의 것인지와 무엇을 켜는지는 처음 쓴 그대로다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcStorePurchaseRepository implements StorePurchaseRepository {

    private static final String COLUMNS =
            "id, user_id, transaction_id, original_transaction_id, product_id, entitlement, environment,"
                    + " purchased_at, expires_at, revoked_at, free_trial, signed_at, recorded_at";

    private final JdbcTemplate jdbc;

    @Override
    public Optional<StorePurchase> save(StorePurchase purchase) {
        // 주인이 있는 계정일 때만 쓴다. 지워진 계정의 구독 알림이 외래 키에 부딪혀 계속 실패하지 않게 한다.
        jdbc.update(
                """
                INSERT INTO store_purchases (%s, updated_at)
                SELECT ?, id, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now() FROM users WHERE id = ?
                ON CONFLICT (transaction_id) DO UPDATE
                   SET expires_at = EXCLUDED.expires_at,
                       revoked_at = EXCLUDED.revoked_at,
                       signed_at = EXCLUDED.signed_at,
                       updated_at = now()
                """
                        .formatted(COLUMNS),
                purchase.id(),
                purchase.transactionId(),
                purchase.originalTransactionId(),
                purchase.productId(),
                purchase.entitlement().name(),
                purchase.environment().name(),
                utc(purchase.purchasedAt()),
                utc(purchase.expiresAt()),
                utc(purchase.revokedAt()),
                purchase.freeTrial(),
                utc(purchase.signedAt()),
                utc(purchase.recordedAt()),
                purchase.userId());
        return findByTransactionId(purchase.transactionId());
    }

    @Override
    public Optional<StorePurchase> findByTransactionId(String transactionId) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM store_purchases WHERE transaction_id = ?",
                        JdbcStorePurchaseRepository::map,
                        transactionId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> findOwnerOfOriginalTransaction(String originalTransactionId) {
        return jdbc
                .query(
                        "SELECT user_id FROM store_purchases WHERE original_transaction_id = ? LIMIT 1",
                        (rs, row) -> rs.getObject(1, UUID.class),
                        originalTransactionId)
                .stream()
                .findFirst();
    }

    @Override
    public List<StorePurchase> findAllByUserId(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM store_purchases WHERE user_id = ? ORDER BY purchased_at",
                JdbcStorePurchaseRepository::map,
                userId);
    }

    private static StorePurchase map(ResultSet rs, int row) throws SQLException {
        return new StorePurchase(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("transaction_id"),
                rs.getString("original_transaction_id"),
                rs.getString("product_id"),
                Entitlement.valueOf(rs.getString("entitlement")),
                StoreEnvironment.valueOf(rs.getString("environment")),
                instant(rs, "purchased_at"),
                instant(rs, "expires_at"),
                instant(rs, "revoked_at"),
                rs.getBoolean("free_trial"),
                instant(rs, "signed_at"),
                instant(rs, "recorded_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}

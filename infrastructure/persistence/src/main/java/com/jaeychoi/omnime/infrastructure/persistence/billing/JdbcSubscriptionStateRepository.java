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

import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionStateRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 구독 하나의 앞날. 쓰기는 {@code signed_at}이 더 새로울 때만 덮는다 — 비교를 SQL 한 문장에 넣어, 읽고 비교하고
 * 쓰는 사이에 다른 알림이 끼어들 틈을 두지 않는다. 주인 계정이 없으면 쓰지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcSubscriptionStateRepository implements SubscriptionStateRepository {

    private static final String COLUMNS =
            "original_transaction_id, user_id, auto_renew, grace_period_expires_at, signed_at";

    private final JdbcTemplate jdbc;

    @Override
    public void save(SubscriptionState state) {
        jdbc.update(
                """
                INSERT INTO store_subscription_states (%s, updated_at)
                SELECT ?, id, ?, ?, ?, now() FROM users WHERE id = ?
                ON CONFLICT (original_transaction_id) DO UPDATE
                   SET auto_renew = EXCLUDED.auto_renew,
                       grace_period_expires_at = EXCLUDED.grace_period_expires_at,
                       signed_at = EXCLUDED.signed_at,
                       updated_at = now()
                 WHERE store_subscription_states.signed_at IS NULL
                    OR EXCLUDED.signed_at IS NULL
                    OR EXCLUDED.signed_at >= store_subscription_states.signed_at
                """
                        .formatted(COLUMNS),
                state.originalTransactionId(),
                state.autoRenew(),
                utc(state.gracePeriodExpiresAt()),
                utc(state.signedAt()),
                state.userId());
    }

    @Override
    public Optional<SubscriptionState> find(String originalTransactionId) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM store_subscription_states WHERE original_transaction_id = ?",
                        JdbcSubscriptionStateRepository::map,
                        originalTransactionId)
                .stream()
                .findFirst();
    }

    @Override
    public List<SubscriptionState> findAllByUserId(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM store_subscription_states WHERE user_id = ?",
                JdbcSubscriptionStateRepository::map,
                userId);
    }

    private static SubscriptionState map(ResultSet rs, int row) throws SQLException {
        return new SubscriptionState(
                rs.getString("original_transaction_id"),
                rs.getObject("user_id", UUID.class),
                rs.getBoolean("auto_renew"),
                instant(rs, "grace_period_expires_at"),
                instant(rs, "signed_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}

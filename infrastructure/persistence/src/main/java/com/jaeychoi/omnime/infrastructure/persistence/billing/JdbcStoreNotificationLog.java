package com.jaeychoi.omnime.infrastructure.persistence.billing;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationLog;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationRecord;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 받은 알림. "처음 받은 것인가"를 {@code ON CONFLICT DO NOTHING}의 영향 행 수로 판정한다 — 같은 알림이 두 워커에
 * 동시에 와도 한쪽만 참을 받는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcStoreNotificationLog implements StoreNotificationLog {

    private final JdbcTemplate jdbc;

    @Override
    public boolean recordIfNew(StoreNotificationRecord record) {
        return jdbc.update(
                        """
                        INSERT INTO store_notifications
                            (notification_id, type, subtype, environment, original_transaction_id, signed_at, received_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (notification_id) DO NOTHING
                        """,
                        record.notificationId(),
                        record.type(),
                        record.subtype(),
                        record.environment().name(),
                        record.originalTransactionId(),
                        utc(record.signedAt()),
                        utc(record.receivedAt()))
                > 0;
    }

    @Override
    public void complete(String notificationId, UUID userId, String outcome) {
        // 주인 계정이 이미 없으면 외래 키에 부딪힌다. 주인은 비우고 결과만 남긴다.
        jdbc.update(
                """
                UPDATE store_notifications
                   SET user_id = (SELECT id FROM users WHERE id = ?), outcome = ?
                 WHERE notification_id = ?
                """,
                userId,
                outcome,
                notificationId);
    }

    @Override
    public List<StoreNotificationRecord> findByUserId(UUID userId, int limit) {
        return jdbc.query(
                """
                SELECT notification_id, type, subtype, environment, original_transaction_id, user_id, outcome,
                       signed_at, received_at
                  FROM store_notifications
                 WHERE user_id = ?
                 ORDER BY received_at DESC
                 LIMIT ?
                """,
                JdbcStoreNotificationLog::map,
                userId,
                limit);
    }

    private static StoreNotificationRecord map(ResultSet rs, int row) throws SQLException {
        return new StoreNotificationRecord(
                rs.getString("notification_id"),
                rs.getString("type"),
                rs.getString("subtype"),
                StoreEnvironment.valueOf(rs.getString("environment")),
                rs.getString("original_transaction_id"),
                rs.getObject("user_id", UUID.class),
                rs.getString("outcome"),
                instant(rs, "signed_at"),
                instant(rs, "received_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}

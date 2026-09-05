package com.jaeychoi.omnime.infrastructure.persistence.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 발송 원장. JPA가 아니라 {@link JdbcTemplate}인 이유는 돌아오는 것이 애그리거트가 아니라 <b>몇 줄이
 * 들어갔는가</b>이기 때문이다. 엔티티로 감싸면 그 숫자를 얻으려고 다시 읽어야 하고, 읽기와 쓰기가
 * 나뉘는 순간 이 표가 막으려던 창이 다시 열린다.
 *
 * <p><b>{@code ON CONFLICT DO NOTHING}이 요점이다.</b> 있는지 보고 없으면 넣는 식으로 나누면 같은
 * 순간에 들어온 둘이 모두 통과한다. Postgres가 기본키로 하나만 통과시키고, 들어간 줄 수가 그대로
 * "내가 가져갔는가"의 답이 된다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcPushDeliveryLedger implements PushDeliveryLedger {

    private final JdbcTemplate jdbc;

    @Override
    public boolean claim(UUID userId, NotificationKey notificationKey, Instant now) {
        return jdbc.update(
                        """
                        INSERT INTO push_deliveries (user_id, notification_key, sent_at)
                        VALUES (?, ?, ?)
                        ON CONFLICT (user_id, notification_key) DO NOTHING
                        """,
                        userId,
                        notificationKey.value(),
                        Timestamp.from(now))
                == 1;
    }

    @Override
    public void release(UUID userId, NotificationKey notificationKey) {
        jdbc.update(
                "DELETE FROM push_deliveries WHERE user_id = ? AND notification_key = ?",
                userId,
                notificationKey.value());
    }

    @Override
    public void forgetSentBefore(Instant threshold) {
        jdbc.update("DELETE FROM push_deliveries WHERE sent_at < ?", Timestamp.from(threshold));
    }
}

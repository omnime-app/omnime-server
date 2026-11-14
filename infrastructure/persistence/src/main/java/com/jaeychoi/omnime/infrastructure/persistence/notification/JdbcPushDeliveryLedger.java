package com.jaeychoi.omnime.infrastructure.persistence.notification;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PendingPush;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 발송 기록이자 다시 보낼 줄. JPA가 아니라 {@link JdbcTemplate}인 이유는 돌아오는 것이 애그리거트가 아니라 <b>몇 줄이 바뀌었는가</b>이기
 * 때문이다. 엔티티로 감싸면 그 숫자를 얻으려고 다시 읽어야 하고, 읽기와 쓰기가 나뉘는 순간 이 표가 막으려던 창이 다시 열린다.
 *
 * <p><b>{@code ON CONFLICT DO NOTHING}이 요점이다.</b> 있는지 보고 없으면 넣는 식으로 나누면 같은 순간에 들어온 둘이 모두
 * 통과한다. Postgres가 기본키로 하나만 통과시키고, 들어간 줄 수가 그대로 "내가 가져갔는가"의 답이 된다.
 *
 * <p><b>다시 보낼 줄을 맡는 것도 한 문장이다.</b> 고르기({@code FOR UPDATE SKIP LOCKED})와 미루기({@code UPDATE})를 한 문장에 묶어,
 * 여러 서버가 함께 불러도 한 줄은 한 서버만 맡는다. 결과를 적는 문장은 모두 시도 번호가 맞을 때만 적는다.
 *
 * <p>알림 내용은 사람이 쓴 글(일정 이름·모임 이름)이 들어가 {@link DataCipher}로 잠그고, 끝난 줄에서는 지운다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcPushDeliveryLedger implements PushDeliveryLedger {

    private static final String SENT = "SENT";
    private static final String FAILED = "FAILED";

    private final JdbcTemplate jdbc;
    private final DataCipher cipher;
    private final ObjectMapper json;

    /**
     * 사용자 행이 없으면 넣지 않고 {@code false}다. 이 문장은 부르는 쪽 트랜잭션 안에서 돌기도 해서, 외래키 오류로 터지면 Postgres가 그
     * 트랜잭션 전체를 망가뜨린다 — 알림 한 통 때문에 승인·마감 같은 일 자체가 되돌아가면 안 된다.
     */
    @Override
    public boolean claim(PendingPush push, Instant now, Instant leaseUntil, Instant expiresAt) {
        return jdbc.update(
                        """
                        INSERT INTO push_deliveries (
                            user_id, notification_key, sent_at, status, attempts, next_attempt_at, expires_at,
                            category, actor_id, even_if_suspended, payload_enc)
                        SELECT ?, ?, ?, 'CLAIMED', ?, ?, ?, ?, ?, ?, ?
                         WHERE EXISTS (SELECT 1 FROM users WHERE id = ?)
                        ON CONFLICT (user_id, notification_key) DO NOTHING
                        """,
                        push.userId(),
                        push.key().value(),
                        Timestamp.from(now),
                        push.attempt(),
                        Timestamp.from(leaseUntil),
                        Timestamp.from(expiresAt),
                        push.category().name(),
                        push.actor(),
                        push.evenIfSuspended(),
                        cipher.seal(payloadOf(push.notification())),
                        push.userId())
                == 1;
    }

    @Override
    public boolean takeFirst(UUID userId, NotificationKey key, Instant leaseUntil) {
        return jdbc.update(
                        """
                        UPDATE push_deliveries SET attempts = 1, next_attempt_at = ?
                         WHERE user_id = ? AND notification_key = ? AND status = 'CLAIMED' AND attempts = 0
                        """,
                        Timestamp.from(leaseUntil),
                        userId,
                        key.value())
                == 1;
    }

    @Override
    public void markSent(UUID userId, NotificationKey key, int attempt, Instant now) {
        finish(SENT, userId, key, attempt, now);
    }

    @Override
    public void markFailed(UUID userId, NotificationKey key, int attempt, Instant now) {
        finish(FAILED, userId, key, attempt, now);
    }

    private void finish(String status, UUID userId, NotificationKey key, int attempt, Instant now) {
        jdbc.update(
                """
                UPDATE push_deliveries SET status = ?, finished_at = ?, next_attempt_at = NULL, payload_enc = NULL
                 WHERE user_id = ? AND notification_key = ? AND status = 'CLAIMED' AND attempts = ?
                """,
                status,
                Timestamp.from(now),
                userId,
                key.value(),
                attempt);
    }

    @Override
    public void retryAt(UUID userId, NotificationKey key, int attempt, Instant nextAttemptAt) {
        jdbc.update(
                """
                UPDATE push_deliveries SET next_attempt_at = ?
                 WHERE user_id = ? AND notification_key = ? AND status = 'CLAIMED' AND attempts = ?
                """,
                Timestamp.from(nextAttemptAt),
                userId,
                key.value(),
                attempt);
    }

    /**
     * 고른 줄의 시도 수를 올리고 다음 시도 시각을 맡음 끝으로 미룬다. 다른 서버가 잡고 있는 줄은 건너뛰고({@code SKIP LOCKED}), 이
     * 문장이 커밋되면 미룬 시각 때문에 다른 서버의 다음 고르기에도 걸리지 않는다.
     */
    @Override
    public Optional<PendingPush> takeDue(Instant now, Instant leaseUntil, int maxAttempts) {
        List<PendingPush> taken = jdbc.query(
                """
                UPDATE push_deliveries d SET attempts = d.attempts + 1, next_attempt_at = ?
                  FROM (SELECT user_id, notification_key FROM push_deliveries
                         WHERE status = 'CLAIMED' AND next_attempt_at <= ? AND expires_at > ? AND attempts < ?
                           AND payload_enc IS NOT NULL
                         ORDER BY next_attempt_at
                         LIMIT 1
                         FOR UPDATE SKIP LOCKED) due
                 WHERE d.user_id = due.user_id AND d.notification_key = due.notification_key
                RETURNING d.user_id, d.notification_key, d.category, d.actor_id, d.even_if_suspended, d.attempts,
                          d.payload_enc
                """,
                this::pendingOf,
                Timestamp.from(leaseUntil),
                Timestamp.from(now),
                Timestamp.from(now),
                maxAttempts);
        return taken.stream().findFirst();
    }

    /** 내용이 비어 다시 보낼 수 없는 줄(운영 사본에서 내용을 비운 경우)도 함께 닫는다. */
    @Override
    public int giveUpDue(Instant now, int maxAttempts) {
        return jdbc.update(
                """
                UPDATE push_deliveries SET status = 'FAILED', finished_at = ?, next_attempt_at = NULL, payload_enc = NULL
                 WHERE status = 'CLAIMED' AND next_attempt_at <= ?
                   AND (expires_at <= ? OR attempts >= ? OR payload_enc IS NULL)
                """,
                Timestamp.from(now),
                Timestamp.from(now),
                Timestamp.from(now),
                maxAttempts);
    }

    @Override
    public void forgetFinishedBefore(Instant threshold) {
        jdbc.update(
                """
                DELETE FROM push_deliveries
                 WHERE sent_at < ? AND (status <> 'CLAIMED' OR expires_at < ?)
                """,
                Timestamp.from(threshold),
                Timestamp.from(threshold));
    }

    private PendingPush pendingOf(ResultSet row, int index) throws SQLException {
        return new PendingPush(
                row.getObject("user_id", UUID.class),
                new NotificationKey(row.getString("notification_key")),
                NotificationCategory.valueOf(row.getString("category")),
                notificationOf(cipher.open(row.getBytes("payload_enc"))),
                row.getObject("actor_id", UUID.class),
                row.getBoolean("even_if_suspended"),
                row.getInt("attempts"));
    }

    private String payloadOf(PushNotification notification) {
        ObjectNode root = json.createObjectNode();
        root.put("title", notification.title());
        root.put("body", notification.body());
        root.put("actions", notification.actions());
        ObjectNode data = root.putObject("data");
        notification.data().forEach(data::put);
        return root.toString();
    }

    private PushNotification notificationOf(String payload) {
        try {
            JsonNode root = json.readTree(payload);
            Map<String, String> data = new LinkedHashMap<>();
            root.path("data")
                    .fields()
                    .forEachRemaining(
                            entry -> data.put(entry.getKey(), entry.getValue().asText()));
            return new PushNotification(
                    root.path("title").asText(), textOrNull(root, "body"), data, textOrNull(root, "actions"));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable push payload", e);
        }
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}

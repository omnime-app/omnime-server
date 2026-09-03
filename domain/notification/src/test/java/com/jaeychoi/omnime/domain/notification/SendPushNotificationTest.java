package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 수신 거부 판정이 이 유스케이스에만 있다. 트리거가 {@link PushGateway}를 직접 부르면 알림을 끈
 * 사용자에게도 발송이 나가므로, 그 규칙을 여기서 고정한다.
 */
class SendPushNotificationTest {

    private final List<UUID> delivered = new ArrayList<>();
    private final PushGateway gateway = (userId, notification) -> delivered.add(userId);

    @Test
    void doesNotSendToAUserWhoTurnedPushOff() {
        UUID userId = UUID.randomUUID();
        SendPushNotification send = new SendPushNotification((recipient, category) -> false, gateway);

        send.send(userId, NotificationCategory.EVENT_REMINDER, notification());

        assertThat(delivered).isEmpty();
    }

    @Test
    void sendsToAUserWhoLeftPushOn() {
        UUID userId = UUID.randomUUID();
        SendPushNotification send = new SendPushNotification((recipient, category) -> true, gateway);

        send.send(userId, NotificationCategory.EVENT_REMINDER, notification());

        assertThat(delivered).containsExactly(userId);
    }

    /**
     * 마스터 스위치 하나로는 답할 수 없는 상태가 실제로 있다. 일정 시작 알림은 받고 제안은 그만
     * 받겠다는 사용자에게, 갈래를 보지 않으면 둘 중 하나가 잘못 간다.
     */
    @Test
    void asksAboutTheCategoryItIsAboutToSend() {
        UUID userId = UUID.randomUUID();
        SendPushNotification send = new SendPushNotification(
                (recipient, category) -> category == NotificationCategory.EVENT_REMINDER, gateway);

        send.send(userId, NotificationCategory.CONNECTED_SOURCE, notification());
        assertThat(delivered).isEmpty();

        send.send(userId, NotificationCategory.EVENT_REMINDER, notification());
        assertThat(delivered).containsExactly(userId);
    }

    private static PushNotification notification() {
        return PushNotification.of("일정이 잡혔어요", "내일 15시 회의");
    }
}

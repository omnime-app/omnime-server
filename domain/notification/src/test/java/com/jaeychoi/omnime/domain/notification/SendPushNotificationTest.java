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
        SendPushNotification send = new SendPushNotification(recipient -> false, gateway);

        send.send(userId, PushNotification.of("일정이 잡혔어요", "내일 15시 회의"));

        assertThat(delivered).isEmpty();
    }

    @Test
    void sendsToAUserWhoLeftPushOn() {
        UUID userId = UUID.randomUUID();
        SendPushNotification send = new SendPushNotification(recipient -> true, gateway);

        send.send(userId, PushNotification.of("일정이 잡혔어요", "내일 15시 회의"));

        assertThat(delivered).containsExactly(userId);
    }
}

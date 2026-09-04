package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 수신 거부 판정이 이 유스케이스에만 있다. 트리거가 {@link PushGateway}를 직접 부르면 알림을 끈
 * 사용자에게도 발송이 나가므로, 그 규칙을 여기서 고정한다.
 */
class SendPushNotificationTest {

    private static final NotificationKey KEY =
            NotificationKey.eventReminder(UUID.randomUUID(), Instant.parse("2026-09-10T15:00:00Z"), 10);
    private static final NotificationKey ANOTHER_KEY =
            NotificationKey.eventReminder(UUID.randomUUID(), Instant.parse("2026-09-11T15:00:00Z"), 10);

    private final List<UUID> delivered = new ArrayList<>();
    private final PushGateway gateway = (userId, notification) -> delivered.add(userId);
    private final InMemoryLedger ledger = new InMemoryLedger();
    private final InMemoryActiveUsers activeUsers = new InMemoryActiveUsers();

    @Test
    void doesNotSendToAUserWhoTurnedPushOff() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> false);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).isEmpty();
    }

    @Test
    void sendsToAUserWhoLeftPushOn() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> true);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).containsExactly(userId);
    }

    /**
     * 마스터 스위치 하나로는 답할 수 없는 상태가 실제로 있다. 일정 시작 알림은 받고 제안은 그만
     * 받겠다는 사용자에게, 갈래를 보지 않으면 둘 중 하나가 잘못 간다.
     */
    @Test
    void asksAboutTheCategoryItIsAboutToSend() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> category == NotificationCategory.EVENT_REMINDER);

        send.send(userId, NotificationCategory.CONNECTED_SOURCE, KEY, notification());
        assertThat(delivered).isEmpty();

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        assertThat(delivered).containsExactly(userId);
    }

    /**
     * 같은 알림이 두 번 뜨는 것은 사용자에게 고장으로 읽힌다. 서버가 여러 대면 같은 회차를 두 대가
     * 함께 들 수 있고, 잠금은 장애 조치·수명 초과·재시도로 새므로 여기서 한 번 더 막아야 한다.
     */
    @Test
    void sendsTheSameNotificationOnlyOnceNoMatterHowManyTimesItIsAsked() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> true);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).containsExactly(userId);
    }

    /** 회차마다 키가 달라야 매일 반복하는 일정의 내일 것이 정상적으로 나간다. */
    @Test
    void sendsAgainWhenTheKeyIsForAnotherOccurrence() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> true);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        send.send(userId, NotificationCategory.EVENT_REMINDER, ANOTHER_KEY, notification());

        assertThat(delivered).hasSize(2);
    }

    /** 수신 거부는 표를 끊기 전에 본다. 끊고 나서 보면 껐다 켠 사용자가 그 알림을 영영 못 받는다. */
    @Test
    void doesNotSpendTheDeliveryTicketOnSomeoneWhoRefusedIt() {
        UUID userId = activeUser();
        sender((recipient, category) -> false).send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        sender((recipient, category) -> true).send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).containsExactly(userId);
    }

    /**
     * <b>탈퇴한 사람에게는 설정을 묻지도 않는다.</b> 정리가 수신 설정 행을 지우고 나면
     * {@code SettingsPushRecipientPolicy}는 행이 없는 것을 "받는다"로 읽으므로, 설정 판정에 기대면
     * 오히려 발송이 열린다.
     */
    @Test
    void doesNotSendToAUserWhoWithdrew() {
        UUID userId = activeUser();
        activeUsers.withdraw(userId);

        sender((recipient, category) -> true).send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).isEmpty();
    }

    /**
     * 탈퇴 확인이 발송 표보다 앞이다. 표를 먼저 끊으면 보내지도 않은 알림이 원장에 남고, 같은 키가
     * 다시 쓰일 수 없게 된다.
     */
    @Test
    void doesNotSpendTheDeliveryTicketOnSomeoneWhoWithdrew() {
        UUID userId = activeUser();
        activeUsers.withdraw(userId);
        sender((recipient, category) -> true).send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(ledger.claim(userId, KEY, Instant.parse("2026-09-10T00:00:00Z")))
                .as("탈퇴한 사용자에게 보내려던 시도는 표를 끊지 않았어야 한다")
                .isTrue();
    }

    private UUID activeUser() {
        UUID userId = UUID.randomUUID();
        activeUsers.with(userId);
        return userId;
    }

    private SendPushNotification sender(PushRecipientPolicy recipients) {
        return new SendPushNotification(
                activeUsers,
                recipients,
                ledger,
                gateway,
                Clock.fixed(Instant.parse("2026-09-10T00:00:00Z"), ZoneOffset.UTC));
    }

    private static PushNotification notification() {
        return PushNotification.of("일정이 잡혔어요", "내일 15시 회의");
    }

    /** 실제 표는 Postgres의 기본키가 끊는다. 여기서는 "같은 것을 두 번 주지 않는다"만 흉내 낸다. */
    private static final class InMemoryLedger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey notificationKey, Instant now) {
            return claimed.add(userId + "|" + notificationKey.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {
            claimed.clear();
        }
    }
}

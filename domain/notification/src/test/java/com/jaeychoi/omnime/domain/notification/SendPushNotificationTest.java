package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    private final PushGateway gateway = (userId, notification) -> {
        delivered.add(userId);
        return new PushDelivery(1, 1);
    };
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

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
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

    /** 정지된 사람에게는 보통의 입구로 가지 않는다(기획 2026-10-08). 표도 끊지 않는다. */
    @Test
    void doesNotSendToASuspendedUserThroughTheUsualEntry() {
        UUID userId = activeUser();
        activeUsers.suspend(userId);

        PushSendOutcome outcome = sender((recipient, category) -> true)
                .send(userId, NotificationCategory.MODERATION, KEY, notification());

        assertThat(outcome).isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(delivered).isEmpty();
        assertThat(ledger.claimed(userId, KEY)).isFalse();
    }

    /** 문의 답변 알림의 입구만 정지된 사람에게도 간다(기획 2026-10-28). 수신 설정과 장부는 그대로 본다. */
    @Test
    void sendsToASuspendedUserOnlyThroughTheEvenIfSuspendedEntry() {
        UUID userId = activeUser();
        activeUsers.suspend(userId);
        SendPushNotification send = sender((recipient, category) -> true);

        PushSendOutcome first = send.sendEvenIfSuspended(userId, NotificationCategory.MODERATION, KEY, notification());
        PushSendOutcome again = send.sendEvenIfSuspended(userId, NotificationCategory.MODERATION, KEY, notification());

        assertThat(first).isEqualTo(PushSendOutcome.DELIVERED);
        assertThat(again).as("같은 키의 두 번째는 장부가 막는다").isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(delivered).containsExactly(userId);
    }

    @Test
    void theEvenIfSuspendedEntryStillRespectsTheSwitch() {
        UUID userId = activeUser();
        activeUsers.suspend(userId);

        sender((recipient, category) -> false)
                .sendEvenIfSuspended(userId, NotificationCategory.MODERATION, KEY, notification());

        assertThat(delivered).isEmpty();
        assertThat(ledger.claimed(userId, KEY)).isFalse();
    }

    /** 탈퇴한 사람·없는 사람에게는 어느 입구로도 가지 않는다. 표도 끊지 않는다. */
    @Test
    void neverSendsToAWithdrawnOrMissingUserEvenThroughTheEvenIfSuspendedEntry() {
        UUID withdrawn = activeUser();
        activeUsers.withdraw(withdrawn);
        UUID missing = UUID.randomUUID();
        SendPushNotification send = sender((recipient, category) -> true);

        assertThat(send.sendEvenIfSuspended(withdrawn, NotificationCategory.MODERATION, KEY, notification()))
                .isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(send.sendEvenIfSuspended(missing, NotificationCategory.MODERATION, KEY, notification()))
                .isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(delivered).isEmpty();
        assertThat(ledger.claimed(withdrawn, KEY)).isFalse();
    }

    /** 몇 명에게 닿았는지를 세는 발송이 읽는 값. 보내지 않은 것과 보냈는데 닿지 않은 것이 갈린다. */
    @Test
    void tellsWhetherThePushWasDeliveredSkippedOrUndelivered() {
        UUID userId = activeUser();
        UUID optedOut = activeUser();
        SendPushNotification send = sender((recipient, category) -> !recipient.equals(optedOut));
        SendPushNotification noDevice = new SendPushNotification(
                activeUsers,
                (recipient, category) -> true,
                ledger,
                (recipient, notification) -> PushDelivery.NONE,
                Clock.fixed(Instant.parse("2026-09-10T00:00:00Z"), ZoneOffset.UTC));

        assertThat(send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification()))
                .isEqualTo(PushSendOutcome.DELIVERED);
        assertThat(send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification()))
                .as("같은 알림의 두 번째")
                .isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(send.send(optedOut, NotificationCategory.EVENT_REMINDER, KEY, notification()))
                .isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(noDevice.send(userId, NotificationCategory.EVENT_REMINDER, ANOTHER_KEY, notification()))
                .isEqualTo(PushSendOutcome.UNDELIVERED);
    }

    /** N1 — 차단 관계인 사람의 행동이 일으킨 알림은 어느 쪽에도 가지 않는다. 모임 전체 알림({@code send})은 그대로다(N2). */
    @Test
    void skipsANotificationCausedBySomeoneInABlockRelationship() {
        UUID me = activeUser();
        UUID blockedActor = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        SendPushNotification send = new SendPushNotification(
                activeUsers,
                (recipient, category) -> true,
                ledger,
                gateway,
                (a, b) -> (a.equals(me) && b.equals(blockedActor)) || (a.equals(blockedActor) && b.equals(me)),
                Clock.fixed(Instant.parse("2026-09-10T00:00:00Z"), ZoneOffset.UTC));

        PushSendOutcome fromBlocked = send.sendFrom(blockedActor, me, NotificationCategory.TEAM, KEY, notification());
        send.sendFrom(friend, me, NotificationCategory.TEAM, ANOTHER_KEY, notification());

        assertThat(fromBlocked).isEqualTo(PushSendOutcome.SKIPPED);
        assertThat(delivered).containsExactly(me);
        assertThat(ledger.claimed(me, KEY)).as("막은 알림은 장부에도 남지 않는다").isFalse();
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

    /**
     * <b>보내지 못한 알림이 영영 가지 못하는 것을 막는다.</b>
     *
     * <p>표를 먼저 끊는 것은 중복을 막기 위해서다. 그런데 끊고 나서 발송이 죽으면 그 표가 남아 다음
     * 시도를 막는다 — 결과는 "두 번 감"이 아니라 <b>"한 번도 못 감"</b>이다. 실제로 그 상태가
     * 관측됐다(원장에 줄 1, 게이트웨이 호출 0).
     */
    @Test
    void releasesTheClaimSoAFailedPushCanBeSentAgain() {
        UUID userId = activeUser();
        boolean[] failedOnce = {false};
        List<UUID> sent = new ArrayList<>();
        PushGateway flaky = (recipient, notification) -> {
            if (!failedOnce[0]) {
                failedOnce[0] = true;
                throw new IllegalStateException("gateway is down");
            }
            sent.add(recipient);
            return new PushDelivery(1, 1);
        };
        SendPushNotification send = new SendPushNotification(
                activeUsers,
                (recipient, category) -> true,
                ledger,
                flaky,
                Clock.fixed(Instant.parse("2026-09-10T00:00:00Z"), ZoneOffset.UTC));

        assertThatThrownBy(() -> send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification()))
                .isInstanceOf(IllegalStateException.class);
        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(sent).as("첫 번째는 죽었고 두 번째가 실제로 나갔다").containsExactly(userId);
    }

    /** 성공한 발송의 표는 남는다. 놓는 것이 실패했을 때뿐이라야 중복을 막는 장치가 살아 있다. */
    @Test
    void keepsTheClaimAfterASuccessfulSend() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> true);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).containsExactly(userId);
    }

    /** 실제 표는 Postgres의 기본키가 끊는다. 여기서는 "같은 것을 두 번 주지 않는다"만 흉내 낸다. */
    private static final class InMemoryLedger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey notificationKey, Instant now) {
            return claimed.add(userId + "|" + notificationKey.value());
        }

        @Override
        public void release(UUID userId, NotificationKey notificationKey) {
            claimed.remove(userId + "|" + notificationKey.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {
            claimed.clear();
        }

        boolean claimed(UUID userId, NotificationKey notificationKey) {
            return claimed.contains(userId + "|" + notificationKey.value());
        }
    }
}

package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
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
    private final InMemoryPushDeliveryLedger ledger = new InMemoryPushDeliveryLedger();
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

        assertThat(ledger.row(userId, KEY))
                .as("탈퇴한 사용자에게 보내려던 시도는 표를 끊지 않았어야 한다")
                .isEmpty();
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
        assertThat(ledger.row(userId, KEY)).isEmpty();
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
        assertThat(ledger.row(userId, KEY)).isEmpty();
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
        assertThat(ledger.row(withdrawn, KEY)).isEmpty();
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
        assertThat(ledger.row(me, KEY)).as("막은 알림은 장부에도 남지 않는다").isEmpty();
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

    /** 성공한 발송의 표는 남는다 — 보냄으로 닫혀 같은 열쇠의 다음 부름을 막는다. */
    @Test
    void keepsTheClaimAfterASuccessfulSend() {
        UUID userId = activeUser();
        SendPushNotification send = sender((recipient, category) -> true);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());

        assertThat(delivered).containsExactly(userId);
        assertThat(status(userId, KEY)).isEqualTo("SENT");
    }

    // ------------------------------------------------------------------ 다시 보내기(at-least-once)

    private final TickingClock clock = new TickingClock(Instant.parse("2026-09-10T00:00:00Z"));

    /**
     * <b>보내지 못한 알림이 영영 가지 못하는 것을 막는다.</b> 예전에는 게이트웨이가 예외로 죽을 때만 표를 놓아 다음 트리거가 다시 보내길
     * 바랐는데, 트리거는 이미 "알렸음"을 저장하고 지나가 다시 부르지 않았다. 이제 표가 다시 보낼 줄이다 — 다시 보내는 작업이 보낸다.
     */
    @Test
    void retriesAPushWhoseGatewayCallBlewUp() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.THROW);
        SendPushNotification send = retrying(gateway);

        assertThat(send.send(userId, NotificationCategory.TEAM, KEY, notification()))
                .isEqualTo(PushSendOutcome.UNDELIVERED);
        assertThat(send.retryDue(10)).as("다음 시도 시각 전에는 고르지 않는다").isZero();

        clock.advance(Duration.ofSeconds(30));
        assertThat(send.retryDue(10)).isOne();

        assertThat(gateway.sent).as("한 번 죽고 두 번째에 닿았다").containsExactly(userId);
        assertThat(status(userId, KEY)).isEqualTo("SENT");
    }

    /** 연결 실패·응답 시간 초과·429·5xx — 게이트웨이가 "다시 보내면 닿는다"고 한 결과도 같다. 기다리는 시간은 두 배씩 는다. */
    @Test
    void retriesARetryableFailureWithGrowingWaits() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.RETRYABLE, Result.RETRYABLE);
        SendPushNotification send = retrying(gateway);

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
        clock.advance(Duration.ofSeconds(30));
        assertThat(send.retryDue(10)).as("두 번째 시도(30초 뒤)도 실패").isOne();
        clock.advance(Duration.ofSeconds(59));
        assertThat(send.retryDue(10)).as("세 번째는 1분 뒤").isZero();
        clock.advance(Duration.ofSeconds(1));
        assertThat(send.retryDue(10)).isOne();

        assertThat(gateway.sent).containsExactly(userId);
        assertThat(gateway.calls).isEqualTo(3);
        assertThat(status(userId, KEY)).isEqualTo("SENT");
    }

    /** 다시 해도 같은 답(그 밖의 4xx)이면 실패로 닫고 다시 보내지 않는다. */
    @Test
    void doesNotRetryAPermanentFailure() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.REJECTED);
        SendPushNotification send = retrying(gateway);

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
        clock.advance(Duration.ofHours(1));

        assertThat(send.retryDue(10)).isZero();
        assertThat(gateway.calls).isOne();
        assertThat(status(userId, KEY)).isEqualTo("FAILED");
    }

    /** 시도 수 상한을 넘기면 실패로 닫는다. */
    @Test
    void givesUpAfterTheLastAttempt() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.RETRYABLE, Result.RETRYABLE, Result.RETRYABLE, Result.RETRYABLE);
        SendPushNotification send = retrying(gateway, new PushRetryPolicy(3, LEASE, Duration.ofSeconds(30), MAX_WAIT));

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
        for (int round = 0; round < 10; round++) {
            clock.advance(Duration.ofMinutes(5));
            send.retryDue(10);
        }

        assertThat(gateway.calls).isEqualTo(3);
        assertThat(gateway.sent).isEmpty();
        assertThat(status(userId, KEY)).isEqualTo("FAILED");
    }

    /** 일정 미리 알림은 10분이 지나면 다시 보내지 않는다 — 늦은 "10분 전"은 이미 시작한 일정이다. */
    @Test
    void doesNotRetryAReminderPastItsUsefulness() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.RETRYABLE, Result.RETRYABLE, Result.RETRYABLE, Result.RETRYABLE);
        SendPushNotification send = retrying(gateway);

        send.send(userId, NotificationCategory.EVENT_REMINDER, KEY, notification());
        clock.advance(Duration.ofMinutes(11));
        assertThat(send.retryDue(10)).isZero();

        assertThat(gateway.calls).isOne();
        assertThat(status(userId, KEY)).isEqualTo("FAILED");
    }

    /** 광고성 알림은 한 번만 — 다시 보내지 않는다(at-most-once). */
    @Test
    void neverRetriesAMarketingPush() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.RETRYABLE);
        SendPushNotification send = retrying(gateway);

        send.send(userId, NotificationCategory.MARKETING, KEY, notification());
        clock.advance(Duration.ofMinutes(1));

        assertThat(send.retryDue(10)).isZero();
        assertThat(gateway.calls).isOne();
        assertThat(status(userId, KEY)).isEqualTo("FAILED");
    }

    /** 다시 보내기 직전에 수신 설정을 다시 본다 — 그 사이에 끈 사람에게는 보내지 않고 닫는다. */
    @Test
    void doesNotRetryToSomeoneWhoTurnedItOffMeanwhile() {
        UUID userId = activeUser();
        boolean[] on = {true};
        Flaky gateway = new Flaky(Result.RETRYABLE);
        SendPushNotification send = new SendPushNotification(
                activeUsers,
                (recipient, category) -> on[0],
                ledger,
                gateway,
                PushSenderBlocks.NONE,
                PushRetryPolicy.DEFAULT,
                Runnable::run,
                clock);

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
        on[0] = false;
        clock.advance(Duration.ofMinutes(1));
        send.retryDue(10);

        assertThat(gateway.calls).isOne();
        assertThat(status(userId, KEY)).isEqualTo("FAILED");
    }

    /** 같은 알림 표식을 싣는다 — 다시 보낸 알림이 기기에서 앞의 것을 덮는다. 열쇠의 해시라 어느 서버에서 만들어도 같다. */
    @Test
    void carriesTheKeysCollapseIdEveryTime() {
        UUID userId = activeUser();
        Flaky gateway = new Flaky(Result.RETRYABLE);
        SendPushNotification send = retrying(gateway);

        send.send(userId, NotificationCategory.TEAM, KEY, notification());
        clock.advance(Duration.ofMinutes(1));
        send.retryDue(10);

        assertThat(gateway.collapseIds).hasSize(2).containsOnly(KEY.collapseId());
        assertThat(KEY.collapseId()).hasSize(64).matches("[0-9a-f]{64}");
    }

    // ------------------------------------------------------------------ 표는 트랜잭션 안에서, 보내기는 커밋 뒤에

    /** 트랜잭션 안에서 부르면 표만 끊고 커밋을 기다린다. 커밋되면 보낸다. */
    @Test
    void claimsInsideTheTransactionAndSendsAfterCommit() {
        UUID userId = activeUser();
        List<Runnable> commit = new ArrayList<>();
        Flaky gateway = new Flaky();
        SendPushNotification send = deferred(gateway, commit);

        assertThat(send.send(userId, NotificationCategory.TEAM, KEY, notification()))
                .isEqualTo(PushSendOutcome.QUEUED);
        assertThat(status(userId, KEY)).as("커밋 전에 표가 있다").isEqualTo("CLAIMED");
        assertThat(gateway.calls).as("커밋 전에는 보내지 않는다").isZero();

        commit.forEach(Runnable::run);

        assertThat(gateway.sent).containsExactly(userId);
        assertThat(status(userId, KEY)).isEqualTo("SENT");
    }

    /** 커밋 직후·보내기 전에 서버가 죽으면 커밋 뒤 일은 돌지 않는다. 표가 남아 있어 맡음이 풀린 뒤 다시 보내는 작업이 한 번 보낸다. */
    @Test
    void aServerThatDiesBetweenCommitAndSendLeavesAClaimTheRetryPicksUp() {
        UUID userId = activeUser();
        List<Runnable> diedBeforeRunning = new ArrayList<>();
        Flaky gateway = new Flaky();
        deferred(gateway, diedBeforeRunning).send(userId, NotificationCategory.TEAM, KEY, notification());
        SendPushNotification anotherServer = retrying(gateway);

        assertThat(anotherServer.retryDue(10)).as("맡음이 풀리기 전에는 건드리지 않는다").isZero();
        clock.advance(LEASE);
        assertThat(anotherServer.retryDue(10)).isOne();
        assertThat(anotherServer.retryDue(10)).isZero();

        assertThat(gateway.sent).containsExactly(userId);
        assertThat(status(userId, KEY)).isEqualTo("SENT");
    }

    /**
     * 커밋이 맡음보다 늦어 다시 보내는 작업이 먼저 가져갔으면 커밋 뒤 일은 보내지 않는다 — 첫 시도를 맡는 일이 하나만 통과한다.
     */
    @Test
    void aLateCommitDoesNotSendWhatTheRetryAlreadyTook() {
        UUID userId = activeUser();
        List<Runnable> commit = new ArrayList<>();
        Flaky gateway = new Flaky();
        deferred(gateway, commit).send(userId, NotificationCategory.TEAM, KEY, notification());
        clock.advance(LEASE);
        retrying(gateway).retryDue(10);

        commit.forEach(Runnable::run);

        assertThat(gateway.sent).containsExactly(userId);
    }

    private static final Duration LEASE = PushRetryPolicy.DEFAULT.lease();
    private static final Duration MAX_WAIT = PushRetryPolicy.DEFAULT.maxBackoff();

    private SendPushNotification retrying(PushGateway gateway) {
        return retrying(gateway, PushRetryPolicy.DEFAULT);
    }

    private SendPushNotification retrying(PushGateway gateway, PushRetryPolicy policy) {
        return new SendPushNotification(
                activeUsers,
                (recipient, category) -> true,
                ledger,
                gateway,
                PushSenderBlocks.NONE,
                policy,
                Runnable::run,
                clock);
    }

    private SendPushNotification deferred(PushGateway gateway, List<Runnable> commit) {
        return new SendPushNotification(
                activeUsers,
                (recipient, category) -> true,
                ledger,
                gateway,
                PushSenderBlocks.NONE,
                PushRetryPolicy.DEFAULT,
                commit::add,
                clock);
    }

    private String status(UUID userId, NotificationKey key) {
        return ledger.row(userId, key).orElseThrow().status();
    }

    private enum Result {
        ACCEPTED,
        RETRYABLE,
        REJECTED,
        THROW
    }

    /** 정해 둔 결과를 차례로 돌려주고, 다 쓰면 받는다. */
    private static final class Flaky implements PushGateway {

        private final List<Result> script;
        private final List<UUID> sent = new ArrayList<>();
        private final List<String> collapseIds = new ArrayList<>();
        private int calls;

        Flaky(Result... script) {
            this.script = new ArrayList<>(List.of(script));
        }

        @Override
        public PushDelivery send(UUID userId, PushNotification notification) {
            throw new AssertionError("the sender must pass the collapse id");
        }

        @Override
        public PushDelivery send(UUID userId, PushNotification notification, String collapseId) {
            calls++;
            collapseIds.add(collapseId);
            Result next = script.isEmpty() ? Result.ACCEPTED : script.removeFirst();
            return switch (next) {
                case ACCEPTED -> {
                    sent.add(userId);
                    yield new PushDelivery(1, 1);
                }
                case RETRYABLE -> new PushDelivery(1, 0, 1);
                case REJECTED -> new PushDelivery(1, 0, 0);
                case THROW -> throw new IllegalStateException("gateway is down");
            };
        }
    }

    private static final class TickingClock extends Clock {

        private Instant now;

        TickingClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

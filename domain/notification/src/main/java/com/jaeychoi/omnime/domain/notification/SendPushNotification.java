package com.jaeychoi.omnime.domain.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 푸시를 보내는 유일한 입구.
 *
 * <p>수신 거부 판정이 여기에만 있다. 트리거가 {@link PushGateway}를 직접 부르면 알림을 끈 사용자에게도
 * 발송이 나간다 — 설정 화면이 거짓말이 되는 것이고, 마케팅성 알림이라면 법적 문제이기도 하다.
 * 그래서 발송을 부르는 쪽은 이 유스케이스만 주입받는다.
 *
 * <p><b>모든 발송이 {@code deliveryKey}를 댄다.</b> 무엇을 한 통으로 볼지는 보내는 쪽만 안다 — 같은
 * 일정의 같은 회차의 같은 미리 알림이 한 통이다. 이 값을 선택으로 두면 급할 때 빠뜨리게 되고, 중복은
 * 빠뜨린 그 자리에서만 난다.
 *
 * <p><b>사람이 아직 있는지를 가장 먼저 본다.</b> 탈퇴한 계정에는 수신 설정도 발송 표도 물을 것이
 * 없다 —— 설정 행이 정리되어 사라졌으면 판정은 오히려 "받는다"로 돌아오고, 표를 먼저 끊으면 보내지도
 * 않은 알림이 원장에 남는다. 정리가 기기 토큰을 지워도 이 확인은 필요하다. 탈퇴가 커밋되는 순간에
 * 이미 도는 중이던 잡이 그 사이를 지나가고, 그 창은 지우기로 막을 수 없다.
 *
 * <p>표를 <b>보내기 전에</b> 끊는다. 보낸 뒤에 끊으면 그 사이에 다른 대가 같은 것을 보낸다.
 *
 * <p><b>표를 끊은 알림은 닿을 때까지 다시 보낸다(at-least-once).</b> 일정 알림은 한 번 못 받는 것이 두 번 받는 것보다 나쁘다(사용자
 * 결정 2026-11-14). 예전에는 보내지 못해도 표가 남아(게이트웨이가 예외를 던질 때만 놓았다) 연결 실패·응답 시간 초과·서버가 보내다
 * 죽음이 모두 영구 누락이었다 — 트리거는 이미 "알렸음"을 저장하고 지나가 다시 고를 주체가 없었다. 이제는 표가 다시 보낼 줄을 겸한다:
 * 처음 보낼 때 맡음 시각을 적어 두고, 다시 보내면 닿을 실패면 다음 시도 시각을 미뤄 적고, {@link #retryDue}가 그 시각에 다시 보낸다.
 * 보내던 서버가 죽어 결과를 못 적어도 맡음이 풀리면 다른 서버가 가져간다.
 *
 * <p><b>표는 부르는 쪽의 트랜잭션 안에서 끊고, 보내기는 커밋 뒤에 한다(transactional outbox).</b> 정기 작업은 "알렸음"
 * 상태를 저장하는 트랜잭션 안에서 이 입구를 부른다. 표를 커밋 뒤에 끊으면 커밋과 표 사이에 서버가 죽었을 때 작업 행은 "알렸음"인데 표가
 * 없어 다시 보낼 줄도 모르는, 흔적 없는 누락이 남는다. 같은 트랜잭션에서 끊으면 둘은 함께 커밋되거나 함께 사라진다. 제공자 호출은 바깥과
 * 주고받는 일이라 트랜잭션을 붙잡지 않게 {@link AfterCommit}으로 미룬다 — 트랜잭션 밖에서 부르면 곧바로 보낸다. 커밋 뒤 보내기 전에
 * 죽으면 맡음이 풀린 뒤 {@link #retryDue}가 보낸다.
 *
 * <p>다시 보내 생기는 기기 쪽 중복은 같은 알림 표식({@link NotificationKey#collapseId})으로 덮는다. 같은 키는 여전히 한 번만 맡는다 —
 * 트리거가 두 번 불러도, 여러 대가 함께 불러도 표는 하나다.
 */
public class SendPushNotification {

    private final ActiveUserChecker users;
    private final PushRecipientPolicy recipients;
    private final PushDeliveryLedger deliveries;
    private final PushGateway push;
    private final PushSenderBlocks blocks;
    private final PushRetryPolicy retry;
    private final AfterCommit afterCommit;
    private final Clock clock;

    public SendPushNotification(
            ActiveUserChecker users,
            PushRecipientPolicy recipients,
            PushDeliveryLedger deliveries,
            PushGateway push,
            Clock clock) {
        this(users, recipients, deliveries, push, PushSenderBlocks.NONE, clock);
    }

    public SendPushNotification(
            ActiveUserChecker users,
            PushRecipientPolicy recipients,
            PushDeliveryLedger deliveries,
            PushGateway push,
            PushSenderBlocks blocks,
            Clock clock) {
        this(users, recipients, deliveries, push, blocks, PushRetryPolicy.DEFAULT, Runnable::run, clock);
    }

    public SendPushNotification(
            ActiveUserChecker users,
            PushRecipientPolicy recipients,
            PushDeliveryLedger deliveries,
            PushGateway push,
            PushSenderBlocks blocks,
            PushRetryPolicy retry,
            AfterCommit afterCommit,
            Clock clock) {
        this.users = users;
        this.recipients = recipients;
        this.deliveries = deliveries;
        this.push = push;
        this.blocks = blocks;
        this.retry = retry;
        this.afterCommit = afterCommit;
        this.clock = clock;
    }

    /**
     * 다른 사람의 행동 때문에 생긴 알림 — 참석했어요·신청했어요·참여를 요청했어요·재촉. <b>둘이 차단 관계면 보내지 않는다</b>(N1) — 어느 쪽이
     * 차단했든. 모임 전체에 가는 알림(모임 삭제·곧 종료·제3자가 정한 조율)은 {@link #send}로 보낸다(N2).
     *
     * <p>판정은 보내는 순간에 한다 — 커밋 뒤에 보내는 알림은 같은 트랜잭션에서 막 생긴 차단까지 본다.
     *
     * @param actor 알림을 일으킨 사람
     */
    public PushSendOutcome sendFrom(
            UUID actor,
            UUID userId,
            NotificationCategory category,
            NotificationKey deliveryKey,
            PushNotification notification) {
        if (blockedBetween(actor, userId)) {
            return PushSendOutcome.SKIPPED;
        }
        if (!users.isActive(userId)) {
            return PushSendOutcome.SKIPPED;
        }
        return deliver(new PendingPush(userId, deliveryKey, category, notification, actor, false, 0));
    }

    /** 대부분의 트리거는 돌려주는 값을 보지 않는다. 몇 명에게 닿았는지를 세어야 하는 발송만 읽는다. */
    public PushSendOutcome send(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!users.isActive(userId)) {
            return PushSendOutcome.SKIPPED;
        }
        return deliver(new PendingPush(userId, deliveryKey, category, notification, null, false, 0));
    }

    /**
     * <b>정지된 사람에게도 보내는 단 하나의 입구</b> — 문의 답변 알림({@code InquiryAnsweredPushes})만 쓴다. 정지 사유를 물은 사람이 답이
     * 온 것을 알 길이 이 알림뿐이라서다(기획 2026-10-28). 다른 발송은 그대로 {@link #send}로 정지된 사람을 건너뛴다.
     *
     * <p>없는 계정·탈퇴한 계정은 여기서도 가장 먼저 거른다. 수신 설정·장부·게이트웨이는 {@link #send}와 같다.
     */
    public PushSendOutcome sendEvenIfSuspended(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!users.existsEvenIfSuspended(userId)) {
            return PushSendOutcome.SKIPPED;
        }
        return deliver(new PendingPush(userId, deliveryKey, category, notification, null, true, 0));
    }

    /**
     * 다시 보낼 때가 된 알림을 {@code limit}통까지 다시 보낸다. 보낸(시도한) 수를 돌려준다.
     *
     * <p><b>분산 락이 없다.</b> 줄 하나를 맡는 일이 원장의 한 문장이라 여러 대가 함께 불러도 한 줄은 한 대만 보낸다. 한 번에 한 줄씩
     * 맡는 이유는 맡음 시간 때문이다 — 여럿을 한꺼번에 맡으면 뒤쪽 줄은 앞쪽을 보내는 동안 맡음이 풀려 다른 서버가 또 보낸다.
     *
     * <p><b>보내기 직전에 판정을 다시 한다.</b> 처음 보낸 뒤 그 사이에 탈퇴했거나, 이 갈래를 껐거나, 일으킨 사람을 차단했으면 다시 보내지
     * 않고 닫는다 — 처음 보낼 때 통과했다는 것이 몇 분 뒤에도 보내도 된다는 뜻은 아니다.
     */
    public int retryDue(int limit) {
        Instant now = clock.instant();
        deliveries.giveUpDue(now, retry.maxAttempts());
        int attempted = 0;
        while (attempted < limit) {
            Instant takenAt = clock.instant();
            Optional<PendingPush> due = deliveries.takeDue(takenAt, takenAt.plus(retry.lease()), retry.maxAttempts());
            if (due.isEmpty()) {
                break;
            }
            PendingPush pending = due.get();
            attempted++;
            if (!stillWanted(pending)) {
                deliveries.markFailed(pending.userId(), pending.key(), pending.attempt(), clock.instant());
                continue;
            }
            attempt(pending);
        }
        return attempted;
    }

    private boolean stillWanted(PendingPush pending) {
        boolean exists = pending.evenIfSuspended()
                ? users.existsEvenIfSuspended(pending.userId())
                : users.isActive(pending.userId());
        return exists
                && recipients.acceptsPush(pending.userId(), pending.category())
                && !blockedBetween(pending.actor(), pending.userId());
    }

    private boolean blockedBetween(UUID actor, UUID userId) {
        return actor != null && !actor.equals(userId) && blocks.between(actor, userId);
    }

    /**
     * 판정하고 표를 끊는다 — 부르는 쪽에 트랜잭션이 있으면 그 안에서. 보내기는 커밋 뒤로 미룬다. 트랜잭션 밖이면 곧바로 보내 결과를
     * 돌려주고, 안이면 {@link PushSendOutcome#QUEUED}다.
     */
    private PushSendOutcome deliver(PendingPush pending) {
        if (!recipients.acceptsPush(pending.userId(), pending.category())) {
            return PushSendOutcome.SKIPPED;
        }
        Instant now = clock.instant();
        if (!deliveries.claim(pending, now, now.plus(retry.lease()), retry.expiresAt(pending.category(), now))) {
            return PushSendOutcome.SKIPPED;
        }
        PushSendOutcome[] outcome = {PushSendOutcome.QUEUED};
        boolean[] stillInThisCall = {true};
        // 트랜잭션 밖이면 곧바로 돈다 — 방금 한 판정을 다시 할 까닭이 없다. 커밋 뒤로 미뤄졌으면 그 사이에 바뀐 것을 본다.
        afterCommit.run(() -> outcome[0] = dispatch(pending, !stillInThisCall[0]));
        stillInThisCall[0] = false;
        return outcome[0];
    }

    /**
     * 커밋된 표의 첫 시도. <b>먼저 첫 시도를 맡는다</b> — 트랜잭션이 맡음 시간보다 길었으면 그 사이 다시 보내는 작업이 이미 가져갔을
     * 수 있고, 그때 둘 다 보내면 중복이다. 커밋 뒤로 미뤄졌으면 맡은 뒤 판정을 한 번 더 한다 — 표를 끊은 뒤 커밋까지 사이에 바뀐
     * 것(같은 트랜잭션의 뒤이은 차단, 다른 요청의 탈퇴)을 본다.
     *
     * <p>여기서 무엇이 실패해도 위로 던지지 않는다. 커밋은 끝났고 표는 남아 있다 — 맡음이 풀리면 {@link #retryDue}가 가져간다.
     */
    private PushSendOutcome dispatch(PendingPush claimed, boolean deferred) {
        try {
            Instant now = clock.instant();
            if (!deliveries.takeFirst(claimed.userId(), claimed.key(), now.plus(retry.lease()))) {
                return PushSendOutcome.SKIPPED;
            }
            PendingPush first = claimed.withAttempt(1);
            if (deferred && !stillWanted(first)) {
                deliveries.markFailed(first.userId(), first.key(), first.attempt(), clock.instant());
                return PushSendOutcome.SKIPPED;
            }
            return attempt(first);
        } catch (RuntimeException leftForRetry) {
            return PushSendOutcome.UNDELIVERED;
        }
    }

    /**
     * 한 번 보내고 결과를 적는다. 게이트웨이가 예외로 죽어도 <b>위로 던지지 않는다</b> — 다시 보낼 줄에 올려 두는 것으로 이 시도의 일은
     * 끝난다. 던지면 여러 사람에게 차례로 보내던 트리거가 거기서 멈추고, 아직 표도 끊지 않은 뒤 사람들의 알림이 통째로 빠진다.
     */
    private PushSendOutcome attempt(PendingPush pending) {
        PushDelivery result;
        try {
            result = push.send(
                    pending.userId(), pending.notification(), pending.key().collapseId());
        } catch (RuntimeException notSent) {
            // 보냈는지 모르는 경우가 아니라 보내지 못한 것이 분명한 경우다 — 다시 보낼 실패로 본다.
            retryOrGiveUp(pending);
            return PushSendOutcome.UNDELIVERED;
        }
        if (result.delivered()) {
            deliveries.markSent(pending.userId(), pending.key(), pending.attempt(), clock.instant());
            return PushSendOutcome.DELIVERED;
        }
        if (result.worthRetrying()) {
            retryOrGiveUp(pending);
        } else {
            deliveries.markFailed(pending.userId(), pending.key(), pending.attempt(), clock.instant());
        }
        return PushSendOutcome.UNDELIVERED;
    }

    private void retryOrGiveUp(PendingPush pending) {
        Instant now = clock.instant();
        if (retry.exhaustedAfter(pending.attempt())) {
            deliveries.markFailed(pending.userId(), pending.key(), pending.attempt(), now);
        } else {
            deliveries.retryAt(
                    pending.userId(),
                    pending.key(),
                    pending.attempt(),
                    now.plus(retry.backoffAfter(pending.attempt())));
        }
    }
}

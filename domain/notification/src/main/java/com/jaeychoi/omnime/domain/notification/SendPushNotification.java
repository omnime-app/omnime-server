package com.jaeychoi.omnime.domain.notification;

import java.time.Clock;
import java.util.UUID;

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
 * <p><b>다만 보내지 못했으면 그 표를 놓는다.</b> 예전에는 남겼고 근거는 "같은 알림이 두 번 뜨는 것이
 * 한 번 못 받는 것보다 나쁘다"였다. 그런데 표가 남으면 다음 시도가 <b>자기가 남긴 표에 막혀</b> 그
 * 알림은 두 번이 아니라 <b>영영 가지 못한다</b> — 실패를 한 번 겪은 사용자가 그 소식을 아예 받지
 * 못하는 것이 기본값이 된다. 실제로 그 일이 관측됐다: 표는 남았는데 게이트웨이는 한 번도 불리지
 * 않은 상태가 시험에서 되풀이 재현됐고, 그 뒤로는 같은 키로 무엇을 해도 닿지 않았다.
 *
 * <p>중복이 걱정되는 자리는 좁다. 놓는 것은 게이트웨이가 <b>예외로 죽었을 때</b>뿐이라, 보냈는지
 * 아닌지가 모호한 경우가 아니라 보내지 못한 것이 분명한 경우다. 그래도 남는 창은 있다 — 제공자에게
 * 닿은 뒤에 응답을 받다 죽으면 다음 시도가 한 번 더 보낸다. 그 창의 크기를 "영영 못 받음"과 맞바꾼다.
 */
public class SendPushNotification {

    private final ActiveUserChecker users;
    private final PushRecipientPolicy recipients;
    private final PushDeliveryLedger deliveries;
    private final PushGateway push;
    private final PushSenderBlocks blocks;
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
        this.users = users;
        this.recipients = recipients;
        this.deliveries = deliveries;
        this.push = push;
        this.blocks = blocks;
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
        if (actor != null && !actor.equals(userId) && blocks.between(actor, userId)) {
            return PushSendOutcome.SKIPPED;
        }
        return send(userId, category, deliveryKey, notification);
    }

    /** 대부분의 트리거는 돌려주는 값을 보지 않는다. 몇 명에게 닿았는지를 세어야 하는 발송만 읽는다. */
    public PushSendOutcome send(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!users.isActive(userId)) {
            return PushSendOutcome.SKIPPED;
        }
        return deliver(userId, category, deliveryKey, notification);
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
        return deliver(userId, category, deliveryKey, notification);
    }

    private PushSendOutcome deliver(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!recipients.acceptsPush(userId, category)) {
            return PushSendOutcome.SKIPPED;
        }
        if (!deliveries.claim(userId, deliveryKey, clock.instant())) {
            return PushSendOutcome.SKIPPED;
        }
        try {
            return push.send(userId, notification).delivered()
                    ? PushSendOutcome.DELIVERED
                    : PushSendOutcome.UNDELIVERED;
        } catch (RuntimeException notSent) {
            // **보내지 못했으면 표를 놓는다.** 그러지 않으면 이 알림은 영영 가지 못한다 — 다음
            // 시도가 방금 자기가 남긴 표에 막힌다. 되돌린 뒤 예외를 그대로 올려 부르는 쪽이 알게 한다.
            deliveries.release(userId, deliveryKey);
            throw notSent;
        }
    }
}

package com.jaeychoi.omnime.domain.notification;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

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
 * <p>표를 <b>보내기 전에</b> 끊는다. 보낸 뒤에 끊으면 그 사이에 다른 대가 같은 것을 보낸다. 발송이
 * 실패해도 표는 남아 다시 보내지 않는데, 그것이 의도다 — 같은 알림이 두 번 뜨는 것은 사용자에게
 * 고장으로 읽히고, 한 번 못 받는 것보다 나쁘다.
 */
@RequiredArgsConstructor
public class SendPushNotification {

    private final ActiveUserChecker users;
    private final PushRecipientPolicy recipients;
    private final PushDeliveryLedger deliveries;
    private final PushGateway push;
    private final Clock clock;

    public void send(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!users.isActive(userId)) {
            return;
        }
        if (!recipients.acceptsPush(userId, category)) {
            return;
        }
        if (!deliveries.claim(userId, deliveryKey, clock.instant())) {
            return;
        }
        push.send(userId, notification);
    }
}

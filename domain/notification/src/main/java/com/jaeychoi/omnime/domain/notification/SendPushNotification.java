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
 * <p>표를 <b>보내기 전에</b> 끊는다. 보낸 뒤에 끊으면 그 사이에 다른 대가 같은 것을 보낸다. 발송이
 * 실패해도 표는 남아 다시 보내지 않는데, 그것이 의도다 — 같은 알림이 두 번 뜨는 것은 사용자에게
 * 고장으로 읽히고, 한 번 못 받는 것보다 나쁘다.
 */
@RequiredArgsConstructor
public class SendPushNotification {

    private final PushRecipientPolicy recipients;
    private final PushDeliveryLedger deliveries;
    private final PushGateway push;
    private final Clock clock;

    public void send(
            UUID userId, NotificationCategory category, NotificationKey deliveryKey, PushNotification notification) {
        if (!recipients.acceptsPush(userId, category)) {
            return;
        }
        if (!deliveries.claim(userId, deliveryKey, clock.instant())) {
            return;
        }
        push.send(userId, notification);
    }
}

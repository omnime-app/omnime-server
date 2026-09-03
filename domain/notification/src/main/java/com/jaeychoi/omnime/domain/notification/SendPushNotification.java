package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 푸시를 보내는 유일한 입구.
 *
 * <p>수신 거부 판정이 여기에만 있다. 트리거가 {@link PushGateway}를 직접 부르면 알림을 끈 사용자에게도
 * 발송이 나간다 — 설정 화면이 거짓말이 되는 것이고, 마케팅성 알림이라면 법적 문제이기도 하다.
 * 그래서 발송을 부르는 쪽은 이 유스케이스만 주입받는다.
 *
 * <p>아직 이 유스케이스를 부르는 트리거는 없다. 무엇이 알림을 촉발하는지(제안 도착, 일정 리마인더)는
 * 해석 경로를 고치는 다른 작업에서 붙는다.
 */
@RequiredArgsConstructor
public class SendPushNotification {

    private final PushRecipientPolicy recipients;
    private final PushGateway push;

    public void send(UUID userId, NotificationCategory category, PushNotification notification) {
        if (!recipients.acceptsPush(userId, category)) {
            return;
        }
        push.send(userId, notification);
    }
}

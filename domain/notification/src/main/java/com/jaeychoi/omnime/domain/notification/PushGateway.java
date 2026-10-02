package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 사용자 한 명에게 푸시를 보낸다.
 *
 * <p><b>도메인 수준의 단위는 사용자다.</b> 한 사람이 기기를 여럿 쓰는 것도, 그중 어느 토큰이
 * sandbox이고 어느 것이 production인지도 어댑터의 사정이다. 여기에 기기나 토큰이 나오면 발송을 부르는
 * 모든 자리가 그 사정을 알아야 한다.
 *
 * <p>제공자 이름도 나오지 않는다. 안드로이드를 붙일 때 FCM 어댑터를 더하는 것으로 끝나야 하고, 그때
 * 이 인터페이스가 바뀌면 도메인이 함께 흔들린다.
 *
 * <p>보내는 입구는 {@link SendPushNotification}이다. 이 포트를 직접 부르면 수신 거부 설정을 건너뛴다.
 */
public interface PushGateway {

    /**
     * 보낼 기기가 없으면 아무 일도 하지 않고 {@link PushDelivery#NONE}을 돌려준다. 제공자 장애로 실패해도 호출자를
     * 깨우지 않는다 — 실패는 돌려주는 수에만 드러난다.
     */
    PushDelivery send(UUID userId, PushNotification notification);
}

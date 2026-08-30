package com.jaeychoi.omnime.domain.integration;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * "이 방의 메시지를 우리에게 보내라"고 제공자에게 걸어 둔 등록 하나.
 *
 * <p>방마다 등록이 필요한 제공자만 행을 만든다. 앱 단위로 구독하는 제공자는 우리가 등록할 것이 없어
 * 행이 생기지 않고, 그것이 오류가 아니다 — 그 경우 "구독한다"는 이미 참이다.
 *
 * <p>{@code secret}은 우리가 만들어 등록 때 넘긴 값이고, 그 제공자가 보낸 이벤트의 서명을 검증하는
 * 열쇠다. 연동 토큰과 같은 이유로 저장 전에 암호화한다 — 이 값이 새면 아무나 우리 수신 엔드포인트에
 * 그 방의 가짜 메시지를 넣을 수 있다.
 */
public record MessageSubscription(
        UUID id,
        UUID connectionId,
        String externalRoomId,
        String externalSubscriptionId,
        String secret,
        MessageSubscriptionStatus status) {

    public static MessageSubscription create(
            UUID connectionId, String externalRoomId, String externalSubscriptionId, String secret) {
        return new MessageSubscription(
                UuidV7.generate(),
                connectionId,
                externalRoomId,
                externalSubscriptionId,
                secret,
                MessageSubscriptionStatus.ACTIVE);
    }

    /** 제공자가 이 구독을 꺼 버렸다. 다시 등록해야 살아나므로 상태만 남긴다. */
    public MessageSubscription disabled() {
        return new MessageSubscription(
                id, connectionId, externalRoomId, externalSubscriptionId, secret, MessageSubscriptionStatus.DISABLED);
    }
}

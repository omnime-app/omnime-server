package com.jaeychoi.omnime.domain.integration.message.subscription;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * "이 연동의 메시지를 우리에게 보내라"고 제공자에게 걸어 둔 등록 하나.
 *
 * <p><b>연동 하나에 등록 하나다.</b> 방마다 걸 수도 있는 제공자(Webex는 웹훅에 {@code roomId} 필터를
 * 받는다)에게도 그렇게 하지 않는다 — 방을 열 개 고르면 웹훅이 열 개 생기고, Webex는 전달이 계속
 * 실패하면 <b>웹훅마다 각각</b> 꺼 버려서 관리할 대상이 방 수만큼 늘어난다. 필터 없이 하나만 걸어
 * 두고 어느 방의 메시지를 남길지는 우리가 고른다. 그 걸러 내기는 {@link ReceiveIntegrationMessage}가
 * 이미 모든 제공자에게 하는 일이라 새로 만들 것이 없다.
 *
 * <p>그래서 방 id를 들고 있지 않다. 등록이 방을 가리키지 않으므로 "이 등록이 어느 방의 것인가"라는
 * 질문 자체가 없다.
 *
 * <p>등록이 필요 없는 제공자는 행을 만들지 않는다. 설치 단위로 이미 모든 메시지를 보내 주는 제공자에게
 * 행이 없는 것은 오류가 아니다 — 그 경우 "구독한다"는 이미 참이다.
 *
 * <p>{@code secret}은 우리가 만들어 등록 때 넘긴 값이고, 그 제공자가 보낸 이벤트의 서명을 검증하는
 * 열쇠다. 연동 토큰과 같은 이유로 저장 전에 암호화한다 — 이 값이 새면 아무나 우리 수신 엔드포인트에
 * 가짜 메시지를 넣을 수 있다.
 */
public record MessageSubscription(
        UUID id, UUID connectionId, String externalSubscriptionId, String secret, MessageSubscriptionStatus status) {

    public static MessageSubscription create(UUID connectionId, String externalSubscriptionId, String secret) {
        return new MessageSubscription(
                UuidV7.generate(), connectionId, externalSubscriptionId, secret, MessageSubscriptionStatus.ACTIVE);
    }

    /** 제공자가 이 구독을 꺼 버렸다. 다시 등록해야 살아나므로 상태만 남긴다. */
    public MessageSubscription disabled() {
        return new MessageSubscription(
                id, connectionId, externalSubscriptionId, secret, MessageSubscriptionStatus.DISABLED);
    }
}

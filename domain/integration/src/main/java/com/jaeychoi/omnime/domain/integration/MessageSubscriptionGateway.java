package com.jaeychoi.omnime.domain.integration;

import java.util.List;

/**
 * "이 방들의 메시지가 우리에게 오도록 만들어라"는 계약. 그것을 어떻게 이루는지는 제공자마다 다르다.
 *
 * <p>방마다 등록이 필요한 제공자는 방 수만큼 웹훅을 만들고, 설치 단위로 이미 모든 메시지를 보내 주는
 * 제공자는 아무것도 하지 않고 빈 목록을 돌려준다. 후자에게 "구독한다"는 이미 참이므로 빈 목록은
 * 실패가 아니다.
 *
 * <p>{@link #subscribe}는 <b>실제로 만들어 낸 것만</b> 돌려준다. 일부가 실패하면 그 방은 목록에서
 * 빠지고, 다음 저장에서 다시 시도된다 — 절반만 성공한 등록을 성공으로 기록하면 사용자는 오지 않는
 * 메시지를 기다리게 된다.
 */
public interface MessageSubscriptionGateway {

    /**
     * @throws MessageSubscriptionFailedException 제공자에게 닿지 못해 아무것도 등록하지 못했다
     */
    List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms);

    /**
     * @throws MessageSubscriptionFailedException 제공자에게 닿지 못해 아무것도 해제하지 못했다
     */
    void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions);
}

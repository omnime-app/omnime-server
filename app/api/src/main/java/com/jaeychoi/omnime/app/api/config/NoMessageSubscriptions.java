package com.jaeychoi.omnime.app.api.config;

import java.util.List;

import com.jaeychoi.omnime.domain.integration.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.MessageSubscriptionGateway;

/**
 * 아무것도 등록하지 않는 구독 게이트웨이. 제공자별 어댑터가 하나도 없을 때 쓰인다.
 *
 * <p>비어 있는 골격이 아니라 <b>정직한 기본값</b>이다. 설치 단위로 이미 모든 메시지를 보내 주는
 * 제공자에게는 이것이 그대로 맞는 동작이고, 방마다 등록이 필요한 제공자의 어댑터가 빈으로 올라오면
 * 그것이 이 자리를 가져간다.
 *
 * <p>등록이 없으면 메시지가 오지 않을 뿐 사용자의 방 선택은 그대로 저장된다. 어댑터가 붙은 뒤 다음
 * 저장에서 그 방들의 구독이 함께 걸린다.
 */
class NoMessageSubscriptions implements MessageSubscriptionGateway {

    @Override
    public List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms) {
        return List.of();
    }

    @Override
    public void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions) {}
}

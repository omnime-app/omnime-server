package com.jaeychoi.omnime.domain.integration.message.subscription;

import java.util.List;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/**
 * "이 연동의 메시지가 우리에게 오도록 만들어라"는 계약. 그것을 어떻게 이루는지는 제공자마다 다르다.
 *
 * <p>등록이 필요한 제공자는 연동마다 하나를 걸고, 설치 단위로 이미 모든 메시지를 보내 주는 제공자는
 * 어댑터 자체가 없다 — 걸 것이 없다는 것이 그 제공자의 정확한 모습이고, 그것을 아무것도 하지 않는
 * 구현으로 적으면 "구독을 걸었다"와 "걸 것이 없었다"가 같은 모양이 된다.
 *
 * <p>{@link InboundEventGateway}와 같이 제공자마다 하나씩 있고 {@link #providerKey}로 고른다. 하나를
 * 모든 제공자에 쓰면 Webex 웹훅을 만드는 어댑터가 Slack 연동을 저장할 때도 불려 나간다.
 *
 * <p><b>등록은 방을 가리키지 않는다.</b> 방마다 거는 것이 가능한 제공자에게도 그렇게 하지 않는다 —
 * 방 수만큼 등록이 늘면 제공자가 전달 실패로 꺼 버리는 대상도 그만큼 늘고, 어느 방을 저장할지는
 * {@link ReceiveIntegrationMessage}가 이미 모든 제공자에게 하는 일이다. 그래서 {@link #subscribe}는
 * 고른 방 목록을 등록 내용으로 쓰지 않는다.
 */
public interface MessageSubscriptionGateway {

    /** {@code integration_providers.provider_key}와 같은 값. */
    String providerKey();

    /**
     * 이 연동에 등록이 하나 있도록 만든다. 이미 있으면 아무것도 하지 않고 빈 목록을 돌려준다 — 새로
     * 만든 것만 저장돼야 제공자 쪽 등록과 우리 행이 하나씩 짝을 이룬다.
     *
     * <p>{@code rooms}는 등록 내용에 들어가지 않는다. 무엇을 저장할지는 도메인이 따로 거르므로 이
     * 값은 "고른 방이 있다"는 사실로만 쓰인다. 그래도 인자로 남겨 두는 이유는 방 단위 등록이 필요한
     * 제공자가 나중에 붙을 수 있어서다.
     *
     * @throws MessageSubscriptionFailedException 제공자에게 닿지 못해 등록하지 못했다
     */
    List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms);

    /**
     * @throws MessageSubscriptionFailedException 제공자에게 닿지 못해 아무것도 해제하지 못했다
     */
    void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions);
}

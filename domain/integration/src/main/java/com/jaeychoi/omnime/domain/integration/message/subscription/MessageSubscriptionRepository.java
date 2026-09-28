package com.jaeychoi.omnime.domain.integration.message.subscription;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 제공자에게 걸어 둔 구독. 연동 행에 딸려 있고 연동이 지워지면 함께 사라진다. */
public interface MessageSubscriptionRepository {

    List<MessageSubscription> findAllByConnectionId(UUID connectionId);

    /**
     * 서명 검증이 비밀값을 되찾는 길이다. 이벤트 본문은 어느 구독이 그것을 보냈는지만 알려 주고, 그
     * 비밀값 없이는 요청이 제공자에게서 온 것인지 확인할 수 없다.
     */
    Optional<MessageSubscription> findByExternalSubscriptionId(String externalSubscriptionId);

    List<MessageSubscription> saveAll(List<MessageSubscription> subscriptions);

    void deleteAll(List<MessageSubscription> subscriptions);
}

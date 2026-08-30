package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 암호화·복호화는 저장소 경계에서만 일어난다. 도메인은 평문 비밀값만 본다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaMessageSubscriptionRepository implements MessageSubscriptionRepository {

    private final MessageSubscriptionJpaRepository subscriptions;
    private final SecretCipher cipher;

    @Override
    public List<MessageSubscription> findAllByConnectionId(UUID connectionId) {
        return subscriptions.findByConnectionIdOrderByExternalSubscriptionIdAsc(connectionId).stream()
                .map(entity -> entity.toDomain(cipher))
                .toList();
    }

    @Override
    public Optional<MessageSubscription> findByExternalSubscriptionId(String externalSubscriptionId) {
        return subscriptions
                .findByExternalSubscriptionId(externalSubscriptionId)
                .map(entity -> entity.toDomain(cipher));
    }

    @Override
    public List<MessageSubscription> saveAll(List<MessageSubscription> toSave) {
        return subscriptions
                .saveAll(toSave.stream()
                        .map(subscription -> MessageSubscriptionEntity.from(subscription, cipher))
                        .toList())
                .stream()
                .map(entity -> entity.toDomain(cipher))
                .toList();
    }

    @Override
    public void deleteAll(List<MessageSubscription> toDelete) {
        subscriptions.deleteAllById(
                toDelete.stream().map(MessageSubscription::id).toList());
    }
}

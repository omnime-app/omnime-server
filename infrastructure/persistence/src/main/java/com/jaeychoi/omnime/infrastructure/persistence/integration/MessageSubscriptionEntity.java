package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionStatus;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 제공자에게 걸어 둔 구독. 연동 하나에 행 하나다.
 *
 * <p>비밀값은 잠긴 채로만 이 테이블에 들어가고 평문은 도메인 record 안에서만 존재한다 — {@link
 * IntegrationConnectionEntity}의 토큰과 같은 취급이다.
 */
@Entity
@Table(name = "integration_message_subscriptions")
class MessageSubscriptionEntity {

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_subscription_id", nullable = false)
    private String externalSubscriptionId;

    /** 잠근 비밀. 열쇠 번호가 값 안에 있다 — 칸 둘이던 옛 모양에는 그것이 없었다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "secret_enc")
    private SealedText secret;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageSubscriptionStatus status;

    protected MessageSubscriptionEntity() {}

    private MessageSubscriptionEntity(MessageSubscription subscription) {
        this.id = subscription.id();
        this.connectionId = subscription.connectionId();
        this.externalSubscriptionId = subscription.externalSubscriptionId();
        this.secret = SealedText.of(subscription.secret());
        this.status = subscription.status();
    }

    static MessageSubscriptionEntity from(MessageSubscription subscription) {
        return new MessageSubscriptionEntity(subscription);
    }

    MessageSubscription toDomain() {
        return new MessageSubscription(id, connectionId, externalSubscriptionId, SealedText.textOf(secret), status);
    }
}

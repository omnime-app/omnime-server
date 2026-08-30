package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.MessageSubscriptionStatus;
import com.jaeychoi.omnime.domain.integration.SecretCipher;

/**
 * 제공자에게 걸어 둔 구독. 비밀값은 암호문과 IV로만 이 테이블에 들어가고 평문은 도메인 record 안에서만
 * 존재한다 — {@link IntegrationConnectionEntity}의 토큰과 같은 취급이다.
 */
@Entity
@Table(name = "integration_message_subscriptions")
class MessageSubscriptionEntity {

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_room_id", nullable = false)
    private String externalRoomId;

    @Column(name = "external_subscription_id", nullable = false)
    private String externalSubscriptionId;

    @Column(nullable = false)
    private byte[] secret;

    @Column(name = "secret_iv", nullable = false)
    private byte[] secretIv;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageSubscriptionStatus status;

    protected MessageSubscriptionEntity() {}

    private MessageSubscriptionEntity(MessageSubscription subscription, SecretCipher cipher) {
        this.id = subscription.id();
        this.connectionId = subscription.connectionId();
        this.externalRoomId = subscription.externalRoomId();
        this.externalSubscriptionId = subscription.externalSubscriptionId();
        EncryptedSecret encrypted = cipher.encrypt(subscription.secret());
        this.secret = encrypted.ciphertext();
        this.secretIv = encrypted.iv();
        this.status = subscription.status();
    }

    static MessageSubscriptionEntity from(MessageSubscription subscription, SecretCipher cipher) {
        return new MessageSubscriptionEntity(subscription, cipher);
    }

    MessageSubscription toDomain(SecretCipher cipher) {
        return new MessageSubscription(
                id,
                connectionId,
                externalRoomId,
                externalSubscriptionId,
                cipher.decrypt(new EncryptedSecret(secretIv, secret)),
                status);
    }
}

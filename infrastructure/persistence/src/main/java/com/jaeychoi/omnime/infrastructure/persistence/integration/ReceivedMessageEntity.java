package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;

@Entity
@Table(name = "integration_received_messages")
class ReceivedMessageEntity {

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_room_id", nullable = false)
    private String externalRoomId;

    @Column(name = "external_message_id", nullable = false)
    private String externalMessageId;

    @Column(nullable = false)
    private String body;

    /** 제공자가 말하는 발생 시각. 재전송으로 다시 와도 이 값은 그대로다. */
    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "received_at", nullable = false)
    private OffsetDateTime receivedAt;

    protected ReceivedMessageEntity() {}

    private ReceivedMessageEntity(ReceivedMessage message) {
        this.id = message.id();
        this.connectionId = message.connectionId();
        this.externalRoomId = message.externalRoomId();
        this.externalMessageId = message.externalMessageId();
        this.body = message.body();
        this.occurredAt = message.occurredAt().atOffset(ZoneOffset.UTC);
        this.receivedAt = message.receivedAt().atOffset(ZoneOffset.UTC);
    }

    static ReceivedMessageEntity from(ReceivedMessage message) {
        return new ReceivedMessageEntity(message);
    }

    ReceivedMessage toDomain() {
        return new ReceivedMessage(
                id,
                connectionId,
                externalRoomId,
                externalMessageId,
                body,
                occurredAt.toInstant(),
                receivedAt.toInstant());
    }
}

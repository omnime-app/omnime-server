package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

@Entity
@Table(name = "integration_received_messages")
class ReceivedMessageEntity {

    /**
     * 선별 상태 컬럼은 저장이 관문 뒤로 옮겨 가면서 뜻을 잃었다 — 여기 있는 행은 전부 통과한 것이다.
     * 컬럼이 {@code NOT NULL}이라 값은 넣어야 하고, 기본값 {@code PENDING}이 그대로 남으면 있지도 않은
     * 상태를 가리키게 되므로 통과를 그대로 적는다. 컬럼 자체는 삭제 대상이다.
     */
    private static final String ACCEPTED = "ACCEPTED";

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_room_id", nullable = false)
    private String externalRoomId;

    @Column(name = "external_message_id", nullable = false)
    private String externalMessageId;

    @Column
    private String body;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "body_enc")
    private SealedText bodyEnc;

    @Column(name = "screening_status", nullable = false)
    private String screeningStatus = ACCEPTED;

    /** 통과시킨 판정의 점수. 앵커를 고칠 때 통과선 근처가 어디였는지를 이 값으로 되짚는다. */
    @Column(name = "relevance_score")
    private Float relevanceScore;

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
        this.bodyEnc = SealedText.of(message.body());
        this.screeningStatus = ACCEPTED;
        this.relevanceScore = message.relevanceScore();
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
                bodyEnc != null ? bodyEnc.text() : body,
                relevanceScore,
                occurredAt.toInstant(),
                receivedAt.toInstant());
    }

    /** 백필이 쓴다. 평문을 읽어 잠근 칸만 채운다 — 평문은 건드리지 않는다. */
    void sealText() {
        this.bodyEnc = SealedText.of(body);
    }
}

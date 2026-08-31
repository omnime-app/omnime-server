package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningStatus;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;

@Entity
@Table(name = "integration_received_messages")
class ReceivedMessageEntity {

    /** 저장 컬럼이 {@code vector(384)}이다. 모델을 바꿔 차원이 달라지면 이 값과 마이그레이션을 함께 옮긴다. */
    private static final int EMBEDDING_DIMENSIONS = 384;

    @Id
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "external_room_id", nullable = false)
    private String externalRoomId;

    @Column(name = "external_message_id", nullable = false)
    private String externalMessageId;

    /** 걸러 낸 메시지는 본문을 지운다. 그래서 비어 있을 수 있다 — 행은 남고 내용만 사라진다. */
    @Column
    private String body;

    /**
     * 수신 시점에 뜬 벡터. 판정은 워커가 하지만 벡터는 메시지와 함께 저장돼야, 워커가 일을 받았을 때
     * 필요한 것이 이미 DB에 있고 큐가 사라져도 복구된다.
     */
    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = EMBEDDING_DIMENSIONS)
    @Column(name = "embedding")
    private float[] embedding;

    @Column(name = "embedding_model")
    private String embeddingModel;

    @Column(name = "screening_status", nullable = false)
    private String screeningStatus;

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
        this.embedding = toArray(message.embedding());
        this.embeddingModel = message.embeddingModel();
        this.screeningStatus = message.screeningStatus().name();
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
                body,
                toList(embedding),
                embeddingModel,
                MessageScreeningStatus.valueOf(screeningStatus),
                relevanceScore,
                occurredAt.toInstant(),
                receivedAt.toInstant());
    }

    /** 빈 벡터는 컬럼을 비운다. 길이 0인 배열을 넣으면 차원이 어긋나 저장이 깨진다. */
    private static float[] toArray(List<Float> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        float[] array = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            array[i] = values.get(i);
        }
        return array;
    }

    private static List<Float> toList(float[] values) {
        if (values == null) {
            return List.of();
        }
        List<Float> boxed = new java.util.ArrayList<>(values.length);
        for (float value : values) {
            boxed.add(value);
        }
        return List.copyOf(boxed);
    }
}

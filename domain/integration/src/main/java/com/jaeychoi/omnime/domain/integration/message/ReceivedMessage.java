package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 연동한 대화방에서 받아 둔 메시지 하나.
 *
 * <p>{@code occurredAt}은 제공자가 말하는 발생 시각이고 {@code receivedAt}은 우리에게 닿은 시각이다.
 * 둘을 합치지 않는 이유는 재전송 때문이다 — 같은 메시지가 5분 뒤에 다시 와도 발생 시각은 그대로여야
 * 하고, 지연이 얼마였는지는 두 값의 차이로만 보인다.
 *
 * <p><b>벡터는 수신 시점에 뜨고 판정은 워커가 한다.</b> 벡터가 메시지와 함께 저장돼 있어야 워커가
 * 일을 받았을 때 필요한 것이 이미 DB에 있고, 큐가 사라져도 복구된다.
 *
 * <p>걸러 낸 메시지는 행을 지우지 않고 {@code body}만 비운다. 통째로 지우면 제공자가 재전송했을 때
 * 중복 판정을 못 해 같은 잡담을 다시 임베딩한다 — 유니크 제약이 계속 일하려면 행이 남아 있어야 한다.
 */
public record ReceivedMessage(
        UUID id,
        UUID connectionId,
        String externalRoomId,
        String externalMessageId,
        String body,
        List<Float> embedding,
        String embeddingModel,
        MessageScreeningStatus screeningStatus,
        Float relevanceScore,
        Instant occurredAt,
        Instant receivedAt) {

    public ReceivedMessage {
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
    }

    public static ReceivedMessage receive(
            UUID connectionId, InboundMessage message, InboundMessageScreening screening, Instant now) {
        InboundMessageRef ref = message.ref();
        return new ReceivedMessage(
                UuidV7.generate(),
                connectionId,
                ref.externalRoomId(),
                ref.externalMessageId(),
                message.text(),
                screening.embedding(),
                screening.model(),
                MessageScreeningStatus.PENDING,
                null,
                ref.occurredAt(),
                now);
    }
}

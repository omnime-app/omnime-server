package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 연동한 대화방에서 받아 둔 메시지 하나.
 *
 * <p>{@code occurredAt}은 제공자가 말하는 발생 시각이고 {@code receivedAt}은 우리에게 닿은 시각이다.
 * 둘을 합치지 않는 이유는 재전송 때문이다 — 같은 메시지가 5분 뒤에 다시 와도 발생 시각은 그대로여야
 * 하고, 지연이 얼마였는지는 두 값의 차이로만 보인다.
 *
 * <p>이 단계는 <b>수신과 저장까지</b>다. 여기서 AI 해석으로 넘기지 않는다.
 */
public record ReceivedMessage(
        UUID id,
        UUID connectionId,
        String externalRoomId,
        String externalMessageId,
        String body,
        Instant occurredAt,
        Instant receivedAt) {

    public static ReceivedMessage receive(UUID connectionId, InboundMessage message, Instant now) {
        InboundMessageRef ref = message.ref();
        return new ReceivedMessage(
                UuidV7.generate(),
                connectionId,
                ref.externalRoomId(),
                ref.externalMessageId(),
                message.text(),
                ref.occurredAt(),
                now);
    }
}

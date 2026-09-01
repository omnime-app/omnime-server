package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.UUID;

/**
 * 선별을 기다리는 메시지 하나. <b>아직 저장되지 않았으므로 우리 쪽 id가 없다</b> — 판정을 통과한
 * 메시지만 저장되고, 그때 비로소 id가 생긴다.
 *
 * <p>그래서 대기열이 id가 아니라 이 값을 통째로 나른다. 판정에 필요한 본문과, 통과했을 때 저장할
 * 것이 전부 들어 있어야 워커가 DB를 앞서 읽지 않는다.
 *
 * <p>{@code occurredAt}은 제공자가 말하는 발생 시각이고 {@code receivedAt}은 웹훅이 우리에게 닿은
 * 시각이다. 뒤엣것을 저장 시점에 다시 찍지 않고 여기 실어 나르는 이유는, 저장이 워커로 밀리면서
 * 그 사이의 대기 시간까지 "닿은 시각"에 섞이기 때문이다. 지연은 두 값의 차이로만 보인다.
 */
public record ScreeningCandidate(
        UUID connectionId,
        String externalRoomId,
        String externalMessageId,
        String text,
        Instant occurredAt,
        Instant receivedAt) {

    public static ScreeningCandidate of(UUID connectionId, InboundMessage message, Instant receivedAt) {
        InboundMessageRef ref = message.ref();
        return new ScreeningCandidate(
                connectionId,
                ref.externalRoomId(),
                ref.externalMessageId(),
                message.text(),
                ref.occurredAt(),
                receivedAt);
    }
}

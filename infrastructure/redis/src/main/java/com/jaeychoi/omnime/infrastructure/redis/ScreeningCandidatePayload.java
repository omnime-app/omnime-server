package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 선별 대기열을 지나갈 때의 모양. 도메인 record를 그대로 직렬화하지 않는 이유는 필드 이름이 바뀌는
 * 순간 큐에 남아 있던 값을 못 읽게 되기 때문이다 — 이 record가 그 계약이다.
 *
 * <p><b>본문이 실린다.</b> 아직 저장되지 않은 메시지를 나르므로 다른 방법이 없다. 그래서 이 값이
 * Redis에 얼마나 머무는지가 곧 보존 기간이다 — 큐에 TTL은 없고, 워커가 꺼내는 순간 사라진다.
 */
record ScreeningCandidatePayload(
        String connectionId,
        String externalRoomId,
        String externalMessageId,
        String text,
        String occurredAt,
        String receivedAt) {

    static ScreeningCandidatePayload from(ScreeningCandidate candidate) {
        return new ScreeningCandidatePayload(
                candidate.connectionId().toString(),
                candidate.externalRoomId(),
                candidate.externalMessageId(),
                candidate.text(),
                candidate.occurredAt().toString(),
                candidate.receivedAt().toString());
    }

    ScreeningCandidate toDomain() {
        return new ScreeningCandidate(
                UUID.fromString(connectionId),
                externalRoomId,
                externalMessageId,
                text,
                Instant.parse(occurredAt),
                Instant.parse(receivedAt));
    }
}

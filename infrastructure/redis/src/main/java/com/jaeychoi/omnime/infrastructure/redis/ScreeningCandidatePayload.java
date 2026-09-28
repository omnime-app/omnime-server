package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.RoomSpeaker;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 선별 대기열을 지나갈 때의 모양. 도메인 record를 그대로 직렬화하지 않는 이유는 필드 이름이 바뀌는
 * 순간 큐에 남아 있던 값을 못 읽게 되기 때문이다 — 이 record가 그 계약이다.
 *
 * <p><b>본문이 실린다.</b> 아직 저장되지 않은 메시지를 나르므로 다른 방법이 없다. 그래서 이 값이
 * Redis에 얼마나 머무는지가 곧 보존 기간이다 — 큐에 TTL은 없고, 워커가 꺼내는 순간 사라진다.
 *
 * <p>받을 사람이 목록이다. 같은 방을 여러 사람이 골랐어도 본문은 한 번만 실린다.
 *
 * <p>방 단위로 받은 메시지는 제공자와 쓴 사람({@code roomProviderKey}·{@code externalAuthorId})을 함께 싣는다 — 관문을 통과하면
 * 방 묶음에 들어가야 해서다. 연동 하나가 읽어 온 글(네이버 밴드)은 둘 다 비어 있다.
 */
record ScreeningCandidatePayload(
        String fetchedByConnectionId,
        List<String> recipientConnectionIds,
        String externalRoomId,
        String externalMessageId,
        String text,
        String occurredAt,
        String receivedAt,
        String roomProviderKey,
        String externalAuthorId) {

    static ScreeningCandidatePayload from(ScreeningCandidate candidate) {
        return new ScreeningCandidatePayload(
                candidate.fetchedByConnectionId().toString(),
                candidate.recipientConnectionIds().stream().map(UUID::toString).toList(),
                candidate.externalRoomId(),
                candidate.externalMessageId(),
                candidate.text(),
                candidate.occurredAt().toString(),
                candidate.receivedAt().toString(),
                candidate.bundled() ? candidate.roomSpeaker().providerKey() : null,
                candidate.bundled() ? candidate.roomSpeaker().externalAuthorId() : null);
    }

    /** 모양이 어긋나면 {@link IllegalArgumentException}이다. 큐가 그것을 "읽을 수 없는 값"으로 버린다. */
    ScreeningCandidate toDomain() {
        if (fetchedByConnectionId == null
                || recipientConnectionIds == null
                || occurredAt == null
                || receivedAt == null) {
            throw new IllegalArgumentException("screening candidate payload is missing required fields");
        }
        return new ScreeningCandidate(
                UUID.fromString(fetchedByConnectionId),
                recipientConnectionIds.stream().map(UUID::fromString).toList(),
                externalRoomId,
                externalMessageId,
                text,
                Instant.parse(occurredAt),
                Instant.parse(receivedAt),
                roomProviderKey == null ? null : new RoomSpeaker(roomProviderKey, externalAuthorId));
    }
}

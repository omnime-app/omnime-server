package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 선별을 기다리는 메시지 하나. <b>아직 저장되지 않았으므로 우리 쪽 id가 없다</b> — 판정을 통과한
 * 메시지만 저장되고, 그때 비로소 id가 생긴다.
 *
 * <p>그래서 대기열이 id가 아니라 이 값을 통째로 나른다. 판정에 필요한 본문과, 통과했을 때 저장할
 * 것이 전부 들어 있어야 워커가 DB를 앞서 읽지 않는다.
 *
 * <p><b>사람 하나가 아니라 방의 메시지 하나다.</b> 같은 방을 고른 사람이 여럿이어도 본문은 한 번 가져오고
 * 관문도 한 번 돈다. 사람마다 갈라지는 것은 관문을 통과한 뒤다 — {@code recipientConnectionIds}의
 * 연동마다 한 줄씩 저장되고 해석 잡도 하나씩 생긴다. 비어 있을 수 없다. 받을 사람이 없는 메시지는 애초에
 * 실리지 않는다.
 *
 * <p>{@code fetchedByConnectionId}는 본문을 가져온 연동이다. 받는 사람 가운데 하나이고, 그 방을 지금 볼 수
 * 있다는 것이 읽기로 증명된 유일한 사람이다. 나머지는 나눠 주기 직전에 구성원인지 따로 확인한다.
 *
 * <p>{@code occurredAt}은 제공자가 말하는 발생 시각이고 {@code receivedAt}은 웹훅이 우리에게 닿은
 * 시각이다. 뒤엣것을 저장 시점에 다시 찍지 않고 여기 실어 나르는 이유는, 저장이 워커로 밀리면서
 * 그 사이의 대기 시간까지 "닿은 시각"에 섞이기 때문이다. 지연은 두 값의 차이로만 보인다.
 *
 * <p>{@code roomSpeaker}가 있으면 <b>방 단위로 한 번 받은 메시지</b>라 관문을 통과한 뒤 방 묶음에 들어간다({@link RoomSpeaker}).
 * 연동 하나가 읽어 온 글(네이버 밴드)에는 없다 — 그 글은 지금처럼 글 하나가 곧 받는 사람 한 명의 요청 하나다. 밴드는 읽기 자체가
 * 연동마다 돌아 "같은 방"을 여럿이 나눠 들지 않으므로 묶을 방이 없다.
 */
public record ScreeningCandidate(
        UUID fetchedByConnectionId,
        List<UUID> recipientConnectionIds,
        String externalRoomId,
        String externalMessageId,
        String text,
        Instant occurredAt,
        Instant receivedAt,
        RoomSpeaker roomSpeaker) {

    public ScreeningCandidate {
        if (recipientConnectionIds == null || recipientConnectionIds.isEmpty()) {
            throw new IllegalArgumentException("a screening candidate needs at least one recipient connection");
        }
        recipientConnectionIds = List.copyOf(recipientConnectionIds);
    }

    /** 방 단위로 한 번 받은 메시지. 관문을 통과하면 방 묶음에 들어간다. */
    public static ScreeningCandidate ofRoom(
            String providerKey,
            UUID fetchedByConnectionId,
            List<UUID> recipientConnectionIds,
            InboundMessage message,
            Instant receivedAt) {
        InboundMessageRef ref = message.ref();
        return new ScreeningCandidate(
                fetchedByConnectionId,
                recipientConnectionIds,
                ref.externalRoomId(),
                ref.externalMessageId(),
                message.text(),
                ref.occurredAt(),
                receivedAt,
                new RoomSpeaker(providerKey, ref.externalAuthorId()));
    }

    /** 방 묶음에 들어가는 메시지인지. 아니면 연동 하나가 읽어 온 글이다(네이버 밴드). */
    public boolean bundled() {
        return roomSpeaker != null;
    }
}

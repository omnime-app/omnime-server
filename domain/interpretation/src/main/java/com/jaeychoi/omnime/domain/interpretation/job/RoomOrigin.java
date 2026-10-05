package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Objects;
import java.util.UUID;

/**
 * 메신저에서 온 요청이 <b>어느 연동의 어느 방</b>에서 왔는지. 잡이 직접 든다.
 *
 * <p>예전에는 잡이 받아 둔 메시지 id 하나만 들고, 해석할 때 그 메시지를 되짚어 연동과 방을 알아냈다. 방 묶음이 들어서며 잡 하나가
 * 메시지 여럿을 담게 됐다 — 어느 메시지를 되짚어도 답은 같으므로 같은 답을 메시지마다 들고 다니지 않고 잡에 한 번 적는다. 메시지
 * 쪽에는 받아 둔 메시지 id({@link RoomPost})만 남는다.
 *
 * <p>쓰는 자리는 둘이다. <b>방은 대상 판정을 좁히는 가산점</b>이고, <b>연동은 자동화 설정을 고르는 키</b>다 — 사용자가
 * 워크스페이스마다 다른 반영 방식을 걸 수 있어야 하고, 그 판정이 이 값에 달려 있다.
 *
 * <p>{@code bundleId}는 이 요청을 낳은 <b>방 묶음</b>이다. 방이 조용해질 때까지 관문을 통과한 메시지를 모아 한 번에 읽는 단위이고,
 * 같은 묶음은 받는 사람마다 잡이 하나다 — {@code (bundleId, connectionId)}가 잡 하나를 가리킨다. 묶음을 나눠 주다 죽어 같은 묶음을
 * 다시 나눠 줘도 잡이 두 번 생기지 않는 것이 이 짝의 유니크 덕분이다. 연동 하나가 읽어 온 글(네이버 밴드)은 묶지 않으므로 비어 있다.
 *
 * <p>연동이 끊기면(행이 지워지면) 잡도 함께 지워진다 — 받아 둔 메시지가 연동과 함께 지워지던 것과 같은 규칙이다.
 *
 * <p>{@code teamId}는 그 연동이 붙은 모임이다(2026-10-05부터 메신저 연동은 모두 모임에 붙는다). 넣을 때 정해 두고 해석이 이것을
 * 보고 <b>모임의 제안</b>을 만든다 — 새 일정만, 종류 없이, 멤버 모두가 함께 보는 한 줄로. 비어 있으면 모임에 붙지 않은 연동인데,
 * 그런 연동은 이제 없다(시험과 지난 잡만).
 */
public record RoomOrigin(UUID connectionId, String externalRoomId, UUID bundleId, UUID teamId) {

    public RoomOrigin {
        Objects.requireNonNull(connectionId, "connectionId");
        Objects.requireNonNull(externalRoomId, "externalRoomId");
    }

    /** 모임 연동에서 온 요청인지. */
    public boolean fromTeam() {
        return teamId != null;
    }

    /** 방 묶음에서 나온 요청인지. 아니면 연동 하나가 읽어 온 글 하나다(네이버 밴드). */
    public boolean bundled() {
        return bundleId != null;
    }
}

package com.jaeychoi.omnime.domain.interpretation.conversation;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 모임 방 턴을 볼 자리 — 보는 사람이 멤버인 <b>진행 중인 모임</b>과, 보는 사람과 차단 사이인 사람(그 사람이 연동한 방의 턴은 빼다).
 * 모임·차단은 다른 도메인의 것이라 부르는 쪽이 채운다. 멤버가 아니게 되면 그 모임 방의 턴은 대화에서 사라진다(2026-10-28 Q1).
 */
public record RoomTurnAudience(Collection<UUID> teamIds, Set<UUID> hiddenOwners) {

    public RoomTurnAudience {
        teamIds = List.copyOf(teamIds);
        hiddenOwners = Set.copyOf(hiddenOwners);
    }

    public static RoomTurnAudience none() {
        return new RoomTurnAudience(List.of(), Set.of());
    }
}

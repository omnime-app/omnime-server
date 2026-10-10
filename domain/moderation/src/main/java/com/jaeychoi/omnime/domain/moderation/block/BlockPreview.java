package com.jaeychoi.omnime.domain.moderation.block;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 차단 확인 시트가 보여 줄 것. 아무것도 고르지 않으면 모두 그대로 남는다(B6).
 *
 * @param teamsToKickFrom 내가 모임장이고 상대가 멤버인 모임(M1) — "모임에서도 내보내기"
 * @param teamsToLeave 상대가 모임장이고 내가 멤버인 모임(M2) — "이 모임에서 나가기"
 * @param theirEvents 상대가 만들고 내가 참석 확정한 앞으로의 일정 — 고르면 내 참석을 취소한다
 * @param myEvents 내가 만들고 상대가 참석 확정한 앞으로의 일정 — 고르면 상대를 뺀다
 */
public record BlockPreview(
        List<BlockedTeam> teamsToKickFrom,
        List<BlockedTeam> teamsToLeave,
        List<SharedEvent> theirEvents,
        List<SharedEvent> myEvents) {

    public BlockPreview {
        teamsToKickFrom = List.copyOf(teamsToKickFrom);
        teamsToLeave = List.copyOf(teamsToLeave);
        theirEvents = List.copyOf(theirEvents);
        myEvents = List.copyOf(myEvents);
    }

    /** 고른 것이 모두 이 시트에 있던 것인가. 밖의 id를 실어 남의 모임·일정을 건드리게 하지 않는다. */
    boolean allows(BlockChoices choices) {
        return ids(teamsToKickFrom.stream().map(BlockedTeam::teamId)).containsAll(choices.kickFromTeamIds())
                && ids(teamsToLeave.stream().map(BlockedTeam::teamId)).containsAll(choices.leaveTeamIds())
                && ids(theirEvents.stream().map(SharedEvent::scheduleId))
                        .containsAll(choices.cancelAttendanceEventIds())
                && ids(myEvents.stream().map(SharedEvent::scheduleId)).containsAll(choices.removeFromEventIds());
    }

    private static Set<UUID> ids(java.util.stream.Stream<UUID> ids) {
        return ids.collect(Collectors.toSet());
    }
}

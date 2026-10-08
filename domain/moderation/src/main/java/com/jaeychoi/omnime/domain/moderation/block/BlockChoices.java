package com.jaeychoi.omnime.domain.moderation.block;

import java.util.Set;
import java.util.UUID;

/**
 * 차단하며 고른 정리. 모두 {@link BlockPreview}에 있던 것이어야 한다.
 *
 * @param kickFromTeamIds 상대를 내보낼 내 모임(M1)
 * @param leaveTeamIds 내가 나갈 상대의 모임(M2)
 * @param cancelAttendanceEventIds 내 참석을 취소할 상대의 일정(S1)
 * @param removeFromEventIds 상대를 뺄 내 일정(S2)
 */
public record BlockChoices(
        Set<UUID> kickFromTeamIds,
        Set<UUID> leaveTeamIds,
        Set<UUID> cancelAttendanceEventIds,
        Set<UUID> removeFromEventIds) {

    public BlockChoices {
        kickFromTeamIds = kickFromTeamIds == null ? Set.of() : Set.copyOf(kickFromTeamIds);
        leaveTeamIds = leaveTeamIds == null ? Set.of() : Set.copyOf(leaveTeamIds);
        cancelAttendanceEventIds = cancelAttendanceEventIds == null ? Set.of() : Set.copyOf(cancelAttendanceEventIds);
        removeFromEventIds = removeFromEventIds == null ? Set.of() : Set.copyOf(removeFromEventIds);
    }

    public static BlockChoices none() {
        return new BlockChoices(Set.of(), Set.of(), Set.of(), Set.of());
    }
}

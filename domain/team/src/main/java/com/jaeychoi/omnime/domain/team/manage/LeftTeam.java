package com.jaeychoi.omnime.domain.team.manage;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;

/**
 * 나가기의 결과.
 *
 * @param team 나간 뒤의 모임. 혼자 남은 모임장이 나갔으면 삭제 대기다
 * @param teamDeleted 혼자 남은 모임장이 나가 모임이 삭제 대기가 되었다
 * @param managerBySchedule 넘긴 일정 → 새 관리자(알림용). 모임장이 나갔으면 비어 있다
 */
public record LeftTeam(Team team, boolean teamDeleted, Map<UUID, UUID> managerBySchedule) {

    public LeftTeam {
        managerBySchedule = Map.copyOf(managerBySchedule);
    }
}

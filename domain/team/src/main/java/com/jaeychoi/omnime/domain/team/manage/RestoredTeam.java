package com.jaeychoi.omnime.domain.team.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;

/**
 * 되살린 모임.
 *
 * @param excludedMemberIds 되살리면 모임 수 한도를 넘게 되어 빠진 멤버. 나간 것처럼 정리되었고 못 들어오는 사람으로 적지 않았다 —
 *     초대로 다시 들어올 수 있다
 */
public record RestoredTeam(Team team, List<UUID> excludedMemberIds) {

    public RestoredTeam {
        excludedMemberIds = List.copyOf(excludedMemberIds);
    }
}

package com.jaeychoi.omnime.domain.team.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;

/**
 * 고친 모임.
 *
 * @param acceptedUserIds 들어오는 방식을 "바로"로 바꾸며 함께 받은 신청자. 자리가 모자라 받지 못한 신청은 기다리는 채로 남는다
 */
public record EditedTeam(Team team, List<UUID> acceptedUserIds) {

    public EditedTeam {
        acceptedUserIds = List.copyOf(acceptedUserIds);
    }
}

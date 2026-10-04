package com.jaeychoi.omnime.domain.team.view;

import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamRole;

/**
 * 한 사람이 보는 모임 하나.
 *
 * @param maxMembers 멤버 자리(모임장 포함). 모임장의 요금제로 잰다
 * @param pendingRequestCount 기다리는 가입 신청 수. 모임장이 아니면 0이다 — 멤버에게는 보이지 않는다
 */
public record TeamDetail(
        Team team, UUID ownerId, TeamRole myRole, int memberCount, int maxMembers, int pendingRequestCount) {

    public boolean isOwner() {
        return myRole == TeamRole.OWNER;
    }
}

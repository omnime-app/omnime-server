package com.jaeychoi.omnime.domain.team.join;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 모임장이 기다리는 가입 신청을 신청한 차례로 본다. */
@RequiredArgsConstructor
public class ListJoinRequests {

    private final Teams teams;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     */
    public List<TeamJoinRequest> list(UUID userId, UUID teamId) {
        TeamState state = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        state.requireOwner(userId);
        return state.pendingRequests();
    }
}

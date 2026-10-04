package com.jaeychoi.omnime.domain.team.invite;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 모임장이 지금 초대(주소·코드·기간·이 초대로 들어온 수·남은 자리)를 본다. */
@RequiredArgsConstructor
public class GetTeamInvite {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     */
    public OwnedTeamInvite get(UUID userId, UUID teamId) {
        TeamState state = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        state.requireOwner(userId);
        return OwnedTeamInvite.of(state, allowances, clock.instant());
    }
}

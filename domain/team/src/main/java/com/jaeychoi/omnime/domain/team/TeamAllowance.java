package com.jaeychoi.omnime.domain.team;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 한 사람에게 허락된 모임 한도. 요금제가 정하지만 이 도메인은 요금제를 모른다 — {@code app:api}가 꺼내 넘긴다.
 *
 * @param maxTeams 함께할 수 있는 모임 수. 내 요금제로 잰다
 * @param maxMembersPerTeam 내가 모임장인 모임 하나의 멤버 수(모임장 포함). 멤버 수는 <b>모임장의</b> 요금제로 잰다
 */
public record TeamAllowance(int maxTeams, int maxMembersPerTeam) {

    public TeamAllowance {
        if (maxTeams < 1 || maxMembersPerTeam < 1) {
            throw new IllegalArgumentException("team limits must be positive: " + maxTeams + ", " + maxMembersPerTeam);
        }
    }

    /**
     * 모임 하나가 더 들어갈 자리가 있는지 본다.
     *
     * @param teamCount 지금 내 모임 수({@link TeamState#teamCountOf})
     * @throws PlanLimitExceededException 내 모임 수가 한도다(402 {@code TEAM_LIMIT})
     */
    public void requireRoomForAnotherTeam(int teamCount) {
        if (teamCount >= maxTeams) {
            throw new PlanLimitExceededException(PlanLimit.TEAM_LIMIT, "모임은 " + maxTeams + "개까지 함께할 수 있어요.");
        }
    }
}

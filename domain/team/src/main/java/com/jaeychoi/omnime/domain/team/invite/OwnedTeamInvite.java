package com.jaeychoi.omnime.domain.team.invite;

import java.time.Instant;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamState;

/**
 * 모임장이 보는 초대 화면.
 *
 * @param invite 초대 행 그 자체. 늘 있다 — 꺼진 초대의 기간도 화면에 쓴다
 * @param issued 초대와 토큰·코드 원문. 꺼졌거나 기간이 지났거나 진행 중인 모임이 아니면 비어 있다({@code live}가 거짓)
 * @param joinedCount 지금 멤버 중 이 회차 초대로 들어온 수
 * @param seatsLeft 모임장의 요금제로 잰 남은 자리. 0보다 작아지지 않는다
 */
public record OwnedTeamInvite(
        TeamInvite invite, IssuedTeamInvite issued, boolean live, int joinedCount, int seatsLeft) {

    /** 모임의 지금 초대로 화면을 채운다. 토큰·코드는 켜진 초대일 때만 푼다. */
    static OwnedTeamInvite of(TeamState state, TeamAllowances allowances, Instant now) {
        TeamInvite invite = state.invite()
                .orElseThrow(
                        () -> new IllegalStateException("team " + state.team().id() + " has no invite row"));
        boolean live = state.team().isActive() && invite.isLiveAt(now);
        int seats = allowances.of(state.ownerId()).maxMembersPerTeam();
        return new OwnedTeamInvite(
                invite,
                live ? state.revealInvite().orElse(null) : null,
                live,
                state.joinedWith(invite.generation()),
                Math.max(0, seats - state.memberCount()));
    }
}

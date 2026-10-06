package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;

/** 초대를 연 사람과 그 모임의 사이. */
public enum MyTeamState {
    NONE,
    /** 이미 멤버(또는 모임장)이다. 삭제 대기 중인 모임의 멤버은 모임장이 아니면 {@link #NONE}이다 — 그 모임은 보이지 않는다. */
    MEMBER,
    /** 가입 신청을 기다리는 중이다. */
    PENDING;

    static MyTeamState of(TeamState state, UUID userId) {
        boolean member = state.roleOf(userId)
                .filter(role -> !state.team().isPendingDelete() || role == TeamRole.OWNER)
                .isPresent();
        if (member) {
            return MEMBER;
        }
        return state.pendingRequestOf(userId).isPresent() ? PENDING : NONE;
    }
}

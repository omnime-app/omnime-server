package com.jaeychoi.omnime.domain.team.join;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;

/** 초대로 들어가도 되는지 본다. 미리보기는 까닭을 싣고, 들어가기는 같은 까닭으로 막는다. */
record JoinGate(TeamAllowances allowances) {

    Optional<JoinBlockedReason> blockedReason(TeamState state, TeamInvite invite, UUID userId, Instant now) {
        if (!invite.isLiveAt(now)) {
            return Optional.of(JoinBlockedReason.INVITE_GONE);
        }
        if (!state.team().isActive()) {
            return Optional.of(JoinBlockedReason.TEAM_ENDED);
        }
        if (state.denied(userId, invite.generation())) {
            return Optional.of(JoinBlockedReason.DENIED);
        }
        if (state.memberCount() >= seats(state)) {
            return Optional.of(JoinBlockedReason.TEAM_FULL);
        }
        if (state.teamCountOf(userId) >= allowances.of(userId).maxTeams()) {
            return Optional.of(JoinBlockedReason.TEAM_LIMIT);
        }
        return Optional.empty();
    }

    /** 까닭이 있으면 그에 맞는 예외로 막는다. */
    void requireOpen(TeamState state, TeamInvite invite, UUID userId, Instant now) {
        Optional<JoinBlockedReason> blocked = blockedReason(state, invite, userId, now);
        if (blocked.isEmpty()) {
            return;
        }
        switch (blocked.get()) {
            case INVITE_GONE -> invite.requireLive(now);
            case TEAM_ENDED -> throw new TeamEndedException(
                    state.team().id(), state.team().status());
            case DENIED -> throw new TeamInviteDeniedException(state.team().id(), invite.generation());
            case TEAM_FULL -> throw new TeamFullException(state.team().id(), seats(state));
            case TEAM_LIMIT -> allowances.of(userId).requireRoomForAnotherTeam(state.teamCountOf(userId));
        }
    }

    private int seats(TeamState state) {
        return allowances.of(state.ownerId()).maxMembersPerTeam();
    }
}

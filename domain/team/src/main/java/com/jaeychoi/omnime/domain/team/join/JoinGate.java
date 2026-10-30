package com.jaeychoi.omnime.domain.team.join;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.invite.TeamOwnerBlockedException;

/**
 * 초대로 들어가도 되는지 본다. 미리보기는 까닭을 싣고, 들어가기는 같은 까닭으로 막는다.
 *
 * <p><b>모임장이 나를 차단했으면 까닭이 아니라 "그런 초대 없음"이다</b>(L1) — 만료·없는 초대와 같은 답이고 미리보기도 주지 않는다. 차단당한
 * 사람에게 차단을 드러내지 않는다(P5).
 */
record JoinGate(TeamAllowances allowances, InviteBlocks blocks) {

    JoinGate(TeamAllowances allowances) {
        this(allowances, InviteBlocks.NONE);
    }

    /** @throws TeamInviteNotFoundException 모임장이 이 사람을 차단했다(404, 없는 초대와 같다) */
    void hideFromBlockedByOwner(TeamState state, UUID userId) {
        if (blocks.blocked(state.ownerId(), userId)) {
            throw new TeamInviteNotFoundException();
        }
    }

    Optional<JoinBlockedReason> blockedReason(TeamState state, TeamInvite invite, UUID userId, Instant now) {
        if (blocks.blocked(userId, state.ownerId())) {
            return Optional.of(JoinBlockedReason.TEAM_OWNER_BLOCKED);
        }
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
            case TEAM_OWNER_BLOCKED -> throw new TeamOwnerBlockedException(
                    state.team().id());
            case INVITE_GONE -> invite.requireLive(now);
            case TEAM_ENDED -> throw new TeamEndedException(
                    state.team().id(), state.team().status());
            case DENIED -> throw new TeamInviteDeniedException(state.team().id(), invite.generation());
            case TEAM_FULL -> throw new TeamFullException(state.team().id(), seats(state));
            case TEAM_LIMIT -> allowances.of(userId).requireRoomForAnotherTeam(state.teamCountOf(userId));
        }
    }

    /** 이 모임의 멤버 자리 수(모임장 포함) — 모임장의 요금제로 잰다. 미리보기도 이 수를 싣는다. */
    int seats(TeamState state) {
        return allowances.of(state.ownerId()).maxMembersPerTeam();
    }
}

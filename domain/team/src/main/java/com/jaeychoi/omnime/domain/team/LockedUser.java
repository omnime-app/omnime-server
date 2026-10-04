package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

import com.jaeychoi.omnime.domain.team.invite.InviteSecrets;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;

/** 잠근 사용자 하나 — 모임을 만들 때만 쓴다(아직 잠글 모임이 없다). {@link Teams#lockedUser} 안에서만 쓴다. */
public interface LockedUser {

    UUID userId();

    /** 이 사람의 모임 수({@link TeamState#teamCountOf}). */
    int teamCount();

    boolean inviteCodeTaken(byte[] codeDigest);

    /** 모임과 모임장 줄과 첫 초대를 함께 넣는다. */
    void insertTeam(Team team, TeamMember owner, TeamInvite invite, InviteSecrets secrets);
}

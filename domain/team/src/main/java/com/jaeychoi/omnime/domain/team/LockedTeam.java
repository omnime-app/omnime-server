package com.jaeychoi.omnime.domain.team;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.invite.InviteSecrets;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 잠근 모임 하나. {@link Teams#locked} 안에서만 쓴다 — 여기서 읽고 센 것은 트랜잭션이 끝날 때까지 다른 들어가기·신청·모임장
 * 바꾸기에 흔들리지 않는다.
 */
public interface LockedTeam extends TeamState {

    /** 모임 칸과 상태를 통째로 쓴다. */
    void save(Team team);

    void addMember(TeamMember member);

    /** 멤버 줄을 빠진 줄로 적는다(지우지 않는다). 이미 없거나 빠졌으면 거짓이다. */
    boolean removeMember(UUID userId, TeamLeaveReason reason, Instant now);

    /** 모임장을 넘길 때 쓴다. 모임장은 늘 한 명이라 <b>먼저 내리고 나중에 올린다</b>. */
    void changeRole(UUID userId, TeamRole role);

    /** 이 회차 초대로는 들어올 수 없게 적는다. 이미 적혀 있으면 그대로 둔다. */
    void deny(UUID userId, int generation, InviteDenialReason reason, Instant now);

    void insertRequest(TeamJoinRequest request);

    /** 기다리던 신청을 정한다. 이미 정해졌으면(받음·거절·취소) 거짓이다. */
    boolean decide(UUID requestId, JoinRequestStatus status, UUID decidedBy, Instant now);

    /** 기다리던 신청을 모두 거절한다. 거절한 수. */
    int declinePendingRequests(UUID decidedBy, Instant now);

    /** 초대 행을 쓴다(모임마다 한 행 — 있으면 바꾼다). 토큰·코드는 해시와 암호문으로만 남는다. */
    void writeInvite(TeamInvite invite, InviteSecrets secrets);

    /** 초대를 끈다(행은 남는다). 이미 꺼져 있으면 거짓이다. */
    boolean revokeInvite(Instant now);

    /** 이 코드가 이미 어느 모임의 초대에 쓰이고 있다. */
    boolean inviteCodeTaken(byte[] codeDigest);

    /**
     * 이 끝나는 날의 곧 끝남 알림을 보냈다고 적는다. 이미 같은 날로 적혀 있으면 거짓이다 — 끝나는 날을 바꾸면 다시 참이 된다.
     */
    boolean markEndingNoticed(Instant endsAt);

    /**
     * 완전 삭제 — 모임 행을 지움 표시로 남긴다(설계 6절). 이름·설명·사진을 비우고, 초대를 거두고 토큰·코드 해시를 비운다(죽은 모임이 초대 코드를
     * 붙잡지 않게). 근무표·근무 규칙 틀도 지움 표시한다. 멤버·신청·거절 기록은 그대로 남고, 모임을 읽는 곳이 보이는 모임 조건으로 거른다.
     * 정리 작업({@link Teams#lockedIfFreeEvenIfHidden})에서만 부른다.
     */
    void purge(Instant now);
}

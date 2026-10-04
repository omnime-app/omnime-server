package com.jaeychoi.omnime.domain.team;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/**
 * 모임 하나의 지금 상태를 읽는 창. {@link Teams#read}로 받으면 잠그지 않은 읽기이고, {@link Teams#locked} 안의
 * {@link LockedTeam}이면 트랜잭션이 끝날 때까지 흔들리지 않는 읽기다.
 */
public interface TeamState {

    Team team();

    UUID ownerId();

    Optional<TeamRole> roleOf(UUID userId);

    /** 멤버 줄 수(모임장 포함). 가입 신청은 세지 않는다. */
    int memberCount();

    /** 모임장 먼저, 그다음 들어온 차례. */
    List<TeamMember> members();

    Optional<TeamInvite> invite();

    /** 토큰·코드를 풀어 함께 준다. 모임장에게 초대를 다시 보여 줄 때만 쓴다. */
    Optional<IssuedTeamInvite> revealInvite();

    /** 지금 멤버 중 이 회차 초대로 들어온 수. */
    int joinedWith(int generation);

    /** 이 사람이 이 회차 초대로는 들어올 수 없다(내보내졌거나 가입이 거절됐다). */
    boolean denied(UUID userId, int generation);

    Optional<TeamJoinRequest> pendingRequestOf(UUID userId);

    /** 기다리는 가입 신청, 신청한 차례. */
    List<TeamJoinRequest> pendingRequests();

    /** 이 모임의 가입 신청 하나(상태 무관). */
    Optional<TeamJoinRequest> request(UUID requestId);

    /**
     * 이 사람의 모임 수 = 모임장·멤버인 진행·끝난 모임 + 진행 중인 모임에 남긴 기다리는 가입 신청. 삭제 대기는 세지 않는다.
     * {@link LockedTeam}에서는 그 사람을 잠근 뒤에만 부른다 — 잠그지 않고 센 수로 막으면 동시에 두 곳에 들어가 한도를 넘는다.
     */
    int teamCountOf(UUID userId);

    /**
     * 이 사람에게 보이는 모임인지 보고 자리를 준다. 삭제 대기 중인 모임은 모임장에게만 보인다.
     *
     * @throws TeamNotFoundException 멤버이 아니거나, 삭제 대기 중인 모임의 멤버이다(404)
     */
    default TeamRole requireVisibleTo(UUID userId) {
        TeamRole role = roleOf(userId).orElseThrow(() -> new TeamNotFoundException(team().id()));
        if (team().isPendingDelete() && role != TeamRole.OWNER) {
            throw new TeamNotFoundException(team().id());
        }
        return role;
    }

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 멤버이지만 모임장이 아니다(403)
     */
    default void requireOwner(UUID userId) {
        if (requireVisibleTo(userId) != TeamRole.OWNER) {
            throw new TeamOwnerOnlyException(team().id());
        }
    }

    /** @throws TeamEndedException 삭제 대기다(410) */
    default void requireNotPendingDelete() {
        if (team().isPendingDelete()) {
            throw new TeamEndedException(team().id(), team().status());
        }
    }

    /** @throws TeamEndedException 진행 중이 아니다(410) */
    default void requireActive() {
        if (!team().isActive()) {
            throw new TeamEndedException(team().id(), team().status());
        }
    }
}

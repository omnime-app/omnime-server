package com.jaeychoi.omnime.domain.team.block;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamLeaveReason;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 차단할 때 모임 쪽에서 하는 일(기획 2026-10-08 M1·M2·M4). 차단하기와 같은 트랜잭션에서 부른다.
 *
 * <ul>
 *   <li><b>내보내기(M1)</b> — 내가 모임장이고 상대가 멤버인 모임에서 고른 것. 내보내기와 같이 상대의 일정은 가장 먼저 참여한 사람에게
 *       넘어가고, 그 회차·지금 회차로는 다시 들어올 수 없다. <b>알림은 보내지 않는다</b> — 차단을 드러내지 않는다(P5).
 *   <li><b>나가기(M2)</b> — 상대가 모임장이고 내가 멤버인 모임에서 고른 것. 내가 만든 일정은 관리자를 묻지 않고 가장 먼저 참여한 사람에게
 *       넘긴다(내보내기와 같은 규칙) — 차단 시트 안에서 일정마다 관리자를 고르게 할 수 없다.
 *   <li><b>가입 신청 지우기(M4)</b> — 둘 사이의 기다리는 가입 신청(상대가 내 모임에, 내가 상대 모임에)을 묻지 않고 취소로 닫는다.
 *       거절이 아니라 취소다 — 신청한 사람에게 "거절됐어요"가 가지 않고 신청 목록에서 사라진다.
 * </ul>
 *
 * <p>삭제 대기 모임은 고를 거리에 넣지 않는다 — 7일 뒤 사라지고 모임장 말고는 보이지도 않는다.
 */
@RequiredArgsConstructor
public class BlockedPairTeams {

    private final Teams teams;
    private final TeamSchedules schedules;
    private final Clock clock;

    /** 내가 모임장이고 상대가 멤버인 모임(M1), 들어온 차례. */
    public List<BlockedPairTeam> ownedWithMember(UUID me, UUID them) {
        return shared(me, them, TeamRole.OWNER, TeamRole.MEMBER);
    }

    /** 상대가 모임장이고 내가 멤버인 모임(M2), 들어온 차례. */
    public List<BlockedPairTeam> joinedOwnedBy(UUID me, UUID them) {
        return shared(me, them, TeamRole.MEMBER, TeamRole.OWNER);
    }

    /**
     * 고른 모임에서 내보내고 나가고, 둘 사이의 기다리는 가입 신청을 닫는다. 고른 모임은 부르는 쪽이 {@link #ownedWithMember}·
     * {@link #joinedOwnedBy}에서 고른 것이어야 한다 — 잠근 뒤 자리를 다시 보고 그사이 바뀌었으면 그 모임은 건너뛴다.
     */
    public void part(UUID me, UUID them, Set<UUID> kickFromTeamIds, Set<UUID> leaveTeamIds) {
        Instant now = clock.instant();
        kickFromTeamIds.stream().sorted().forEach(teamId -> kick(teamId, me, them, now));
        leaveTeamIds.stream().sorted().forEach(teamId -> leave(teamId, me, them, now));
        cancelPendingRequests(them, me, me, now);
        cancelPendingRequests(me, them, me, now);
    }

    private List<BlockedPairTeam> shared(UUID me, UUID them, TeamRole mine, TeamRole theirs) {
        return teams.teamsOf(me).stream()
                .filter(state -> !state.team().isPendingDelete())
                .filter(state -> state.roleOf(me).orElse(null) == mine
                        && state.roleOf(them).orElse(null) == theirs)
                .map(state ->
                        new BlockedPairTeam(state.team().id(), state.team().name()))
                .toList();
    }

    private void kick(UUID teamId, UUID owner, UUID member, Instant now) {
        teams.locked(teamId, List.of(), locked -> {
            if (locked.team().isPendingDelete() || locked.roleOf(owner).orElse(null) != TeamRole.OWNER) {
                return false;
            }
            Optional<TeamMember> found = locked.members().stream()
                    .filter(candidate -> candidate.userId().equals(member) && candidate.role() == TeamRole.MEMBER)
                    .findFirst();
            if (found.isEmpty()) {
                return false;
            }
            schedules.detach(teamId, member, ScheduleManagers.automatic());
            locked.removeMember(member, TeamLeaveReason.BLOCKED, now);
            if (found.get().joinedGeneration() != null) {
                locked.deny(member, found.get().joinedGeneration(), InviteDenialReason.KICKED, now);
            }
            locked.invite()
                    .ifPresent(invite -> locked.deny(member, invite.generation(), InviteDenialReason.KICKED, now));
            return true;
        });
    }

    private void leave(UUID teamId, UUID me, UUID owner, Instant now) {
        teams.locked(teamId, List.of(), locked -> {
            if (locked.roleOf(me).orElse(null) != TeamRole.MEMBER
                    || locked.roleOf(owner).orElse(null) != TeamRole.OWNER) {
                return false;
            }
            schedules.detach(teamId, me, ScheduleManagers.automatic());
            return locked.removeMember(me, TeamLeaveReason.BLOCKED, now);
        });
    }

    /** {@code applicant}가 {@code owner}의 모임에 남긴 기다리는 신청을 취소로 닫는다. 알리지 않는다. */
    private void cancelPendingRequests(UUID applicant, UUID owner, UUID decidedBy, Instant now) {
        for (TeamJoinRequest request : teams.pendingRequestsBy(applicant)) {
            Optional<TeamState> state = teams.read(request.teamId());
            if (state.isEmpty() || !owner.equals(state.get().ownerId())) {
                continue;
            }
            teams.locked(
                    request.teamId(),
                    List.of(),
                    locked -> locked.decide(request.id(), JoinRequestStatus.CANCELED, decidedBy, now));
        }
    }
}

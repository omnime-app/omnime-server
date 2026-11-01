package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamLeaveReason;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 멤버을 내보낸다. 그 사람이 만든 일정은 일정마다 가장 먼저 참여한 사람에게 넘어가고, 그 사람이 들어온 회차와 지금 회차로는
 * 다시 들어올 수 없게 적는다 — 모임장이 새 초대를 만들면 그것으로는 들어올 수 있다.
 */
@RequiredArgsConstructor
public class KickTeamMember {

    private final Teams teams;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 삭제 대기다(410)
     * @throws TeamMemberNotFoundException 그 사람이 멤버이 아니다(404)
     * @throws InvalidTeamException 모임장 자신을 골랐다(400)
     */
    public void kick(UUID userId, UUID teamId, UUID memberId) {
        Instant now = clock.instant();
        teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    locked.requireNotPendingDelete();
                    TeamMember member = locked.members().stream()
                            .filter(candidate -> candidate.userId().equals(memberId))
                            .findFirst()
                            .orElseThrow(() -> new TeamMemberNotFoundException(teamId, memberId));
                    if (member.role() == TeamRole.OWNER) {
                        throw new InvalidTeamException(InvalidTeamException.Reason.TARGET_IS_OWNER);
                    }
                    schedules.detach(teamId, memberId, ScheduleManagers.automatic());
                    locked.removeMember(memberId, TeamLeaveReason.KICKED, now);
                    if (member.joinedGeneration() != null) {
                        locked.deny(memberId, member.joinedGeneration(), InviteDenialReason.KICKED, now);
                    }
                    locked.invite()
                            .ifPresent(invite ->
                                    locked.deny(memberId, invite.generation(), InviteDenialReason.KICKED, now));
                    events.memberRemoved(locked.team(), memberId, now);
                    return member;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}

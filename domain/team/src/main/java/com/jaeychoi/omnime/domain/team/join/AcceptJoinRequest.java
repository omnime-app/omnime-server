package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 가입 신청을 받는다. 누르는 사람은 모임장이지만 잠그는 사용자는 <b>신청자</b>다(사용자 → 모임 차례). 신청은 이미 신청자의
 * 모임 수에 들어 있으므로 멤버이 되어도 그 수는 늘지 않는다 — 멤버 수만 센다.
 */
@RequiredArgsConstructor
public class AcceptJoinRequest {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final TeamEvents events;
    private final TeamSchedules schedules;
    private final Clock clock;

    /** 모임 일정을 모르는 조립(시험). */
    public AcceptJoinRequest(Teams teams, TeamAllowances allowances, TeamEvents events, Clock clock) {
        this(teams, allowances, events, TeamSchedules.NONE, clock);
    }

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 진행 중인 모임이 아니다(410)
     * @throws TeamJoinRequestNotFoundException 이 모임에 그 신청이 없다(404)
     * @throws TeamJoinRequestDecidedException 그 신청이 이미 정해졌다(409)
     * @throws TeamFullException 멤버 자리가 다 찼다(409). 신청은 기다리는 채로 남는다
     */
    public TeamJoinRequest accept(UUID userId, UUID teamId, UUID requestId) {
        TeamJoinRequest found = teams.findRequest(requestId)
                .filter(request -> request.teamId().equals(teamId))
                .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId));
        Instant now = clock.instant();
        return teams.locked(teamId, List.of(found.userId()), locked -> {
                    locked.requireOwner(userId);
                    locked.requireActive();
                    TeamJoinRequest request = locked.request(requestId)
                            .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId))
                            .requirePending();
                    int seats = allowances.of(locked.ownerId()).maxMembersPerTeam();
                    if (locked.memberCount() >= seats) {
                        throw new TeamFullException(teamId, seats);
                    }
                    locked.decide(requestId, JoinRequestStatus.ACCEPTED, userId, now);
                    locked.addMember(TeamMember.joined(teamId, request.userId(), request.inviteGeneration(), now));
                    schedules.memberJoined(teamId, request.userId());
                    TeamJoinRequest accepted = new TeamJoinRequest(
                            request.id(),
                            teamId,
                            request.userId(),
                            request.inviteGeneration(),
                            JoinRequestStatus.ACCEPTED,
                            request.createdAt(),
                            now,
                            userId);
                    events.joinApproved(locked.team(), accepted);
                    return accepted;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}

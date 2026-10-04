package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.LockedTeam;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamChangedException;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 모임을 고친다. 고치기 충돌은 {@code version}으로 가른다.
 *
 * <p>들어오는 방식을 "모임장이 받으면"에서 "바로"로 바꾸며 {@code acceptPending}이면 기다리던 신청을 신청한 차례로 자리가 되는
 * 만큼 받는다. 받는 신청자를 잠가야 하므로(사용자 → 모임) 신청자 목록을 먼저 읽고 잠근다 — 그 사이 새로 들어온 신청은 이번에
 * 받지 않고 남긴다. 받은 신청자마다 {@link TeamEvents#joinApproved}를 알린다.
 */
@RequiredArgsConstructor
public class EditTeam {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final Clock clock;

    /**
     * @param version 앱이 읽은 모임의 {@code version}
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 진행 중인 모임이 아니다(410)
     * @throws TeamChangedException 그 사이 모임이 바뀌었다(409)
     * @throws InvalidTeamException 끝나는 날이 지났다(400)
     * @throws TeamEndsBeforeSchedulesException 끝나는 날이 앞으로 일정보다 앞이다(409)
     */
    public EditedTeam edit(UUID userId, UUID teamId, long version, TeamDraft draft, boolean acceptPending) {
        Instant now = clock.instant();
        TeamState before = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        List<UUID> requesters = opensTheDoor(before.team(), draft, acceptPending)
                ? before.pendingRequests().stream().map(TeamJoinRequest::userId).toList()
                : List.of();
        return teams.locked(teamId, requesters, locked -> {
                    locked.requireOwner(userId);
                    locked.requireActive();
                    Team team = locked.team();
                    if (team.version() != version) {
                        throw new TeamChangedException(teamId, version, team.version());
                    }
                    if (draft.endsAt() != null && !Objects.equals(draft.endsAt(), team.endsAt())) {
                        draft.requireEndsAfter(now);
                        Optional<Instant> latest = schedules.latestUpcomingEndOf(teamId);
                        if (latest.isPresent() && latest.get().isAfter(draft.endsAt())) {
                            throw new TeamEndsBeforeSchedulesException(teamId, latest.get());
                        }
                    }
                    Team edited = team.edited(draft, now);
                    locked.save(edited);
                    List<UUID> accepted = opensTheDoor(team, draft, acceptPending)
                            ? acceptWaiting(locked, edited, requesters, userId, now)
                            : List.of();
                    return new EditedTeam(edited, accepted);
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }

    private static boolean opensTheDoor(Team team, TeamDraft draft, boolean acceptPending) {
        return acceptPending && team.joinPolicy() == JoinPolicy.APPROVAL && draft.joinPolicy() == JoinPolicy.AUTO;
    }

    /** 잠근 신청자의 기다리는 신청을 신청한 차례로 자리가 되는 만큼 받는다. */
    private List<UUID> acceptWaiting(
            LockedTeam locked, Team edited, List<UUID> lockedRequesters, UUID ownerId, Instant now) {
        int seats = allowances.of(locked.ownerId()).maxMembersPerTeam();
        List<UUID> accepted = new ArrayList<>();
        for (TeamJoinRequest request : locked.pendingRequests()) {
            if (locked.memberCount() >= seats) {
                break;
            }
            if (!lockedRequesters.contains(request.userId())) {
                continue;
            }
            if (locked.decide(request.id(), JoinRequestStatus.ACCEPTED, ownerId, now)) {
                locked.addMember(
                        TeamMember.joined(locked.team().id(), request.userId(), request.inviteGeneration(), now));
                schedules.memberJoined(locked.team().id(), request.userId());
                accepted.add(request.userId());
                events.joinApproved(edited, request);
            }
        }
        return accepted;
    }
}

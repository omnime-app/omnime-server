package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteGoneException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 초대(토큰·코드)로 모임에 들어간다. 바로 들어오기면 멤버이 되고, 모임장이 받으면이면 가입 신청을 남긴다.
 *
 * <p><b>동시에 들어올 때.</b> 들어오는 사람을 먼저 잠그고(내 모임 수) 모임을 잠근 뒤(멤버 수) 초대·상태·자리를 다시 읽고 센다.
 * 마지막 자리에 두 사람이 오면 먼저 잠근 사람만 들어가고, 뒤 사람은 새로 세어 {@link TeamFullException}을 받는다. 한 사람이 두
 * 모임에 동시에 들어가도 사용자 잠금이 줄 세워 내 모임 수를 넘지 않는다.
 */
public class JoinTeam {

    private final Teams teams;
    private final InviteLookup lookup;
    private final JoinGate gate;
    private final TeamEvents events;
    private final TeamSchedules schedules;
    private final Clock clock;

    public JoinTeam(
            Teams teams,
            TeamAllowances allowances,
            InviteCodeDigest digest,
            InviteCodeAttempts attempts,
            TeamEvents events,
            TeamSchedules schedules,
            Clock clock) {
        this(teams, allowances, digest, attempts, events, schedules, InviteBlocks.NONE, clock);
    }

    public JoinTeam(
            Teams teams,
            TeamAllowances allowances,
            InviteCodeDigest digest,
            InviteCodeAttempts attempts,
            TeamEvents events,
            TeamSchedules schedules,
            InviteBlocks blocks,
            Clock clock) {
        this.teams = teams;
        this.lookup = new InviteLookup(teams, digest, attempts);
        this.gate = new JoinGate(allowances, blocks);
        this.events = events;
        this.schedules = schedules;
        this.clock = clock;
    }

    /** 모임 일정을 모르는 조립(시험). */
    public JoinTeam(
            Teams teams,
            TeamAllowances allowances,
            InviteCodeDigest digest,
            InviteCodeAttempts attempts,
            TeamEvents events,
            Clock clock) {
        this(teams, allowances, digest, attempts, events, TeamSchedules.NONE, clock);
    }

    /**
     * @throws TeamInviteNotFoundException 그런 토큰·코드가 없거나, 모임장이 나를 차단했다(404 — 차단을 드러내지 않는다)
     * @throws com.jaeychoi.omnime.domain.team.invite.TeamOwnerBlockedException 내가 모임장을 차단했다(403)
     * @throws TeamInviteCodeAttemptsException 코드를 너무 많이 틀렸다(429)
     * @throws TeamInviteGoneException 초대가 꺼졌거나 기간이 지났다(410)
     * @throws TeamEndedException 끝났거나 삭제 대기인 모임이다(410)
     * @throws TeamInviteDeniedException 이 회차로는 들어올 수 없다(403)
     * @throws TeamFullException 멤버 자리가 다 찼다(409)
     * @throws PlanLimitExceededException 내 모임 수가 한도다(402 {@code TEAM_LIMIT})
     */
    public JoinedTeam join(UUID userId, InviteKey key) {
        TeamInvite found = lookup.find(userId, key);
        Instant now = clock.instant();
        return teams.locked(found.teamId(), List.of(userId), locked -> {
                    TeamInvite invite = lookup.current(locked, found);
                    UUID teamId = locked.team().id();
                    switch (MyTeamState.of(locked, userId)) {
                        case MEMBER -> {
                            return new JoinedTeam(teamId, JoinOutcome.ALREADY_MEMBER, null);
                        }
                        case PENDING -> {
                            Optional<TeamJoinRequest> pending = locked.pendingRequestOf(userId);
                            return new JoinedTeam(
                                    teamId,
                                    JoinOutcome.ALREADY_REQUESTED,
                                    pending.map(TeamJoinRequest::id).orElse(null));
                        }
                        case NONE -> {}
                    }
                    gate.hideFromBlockedByOwner(locked, userId);
                    gate.requireOpen(locked, invite, userId, now);
                    if (locked.team().joinPolicy() == JoinPolicy.AUTO) {
                        TeamMember member = TeamMember.joined(teamId, userId, invite.generation(), now);
                        locked.addMember(member);
                        schedules.memberJoined(teamId, userId);
                        events.memberJoined(locked.team(), locked.ownerId(), member);
                        return new JoinedTeam(teamId, JoinOutcome.JOINED, null);
                    }
                    TeamJoinRequest request = TeamJoinRequest.pending(teamId, userId, invite.generation(), now);
                    locked.insertRequest(request);
                    events.joinRequested(locked.team(), locked.ownerId(), request);
                    return new JoinedTeam(teamId, JoinOutcome.REQUESTED, request.id());
                })
                .orElseThrow(TeamInviteNotFoundException::new);
    }
}

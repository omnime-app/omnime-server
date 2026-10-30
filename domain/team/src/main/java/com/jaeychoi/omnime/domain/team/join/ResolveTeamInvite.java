package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

/**
 * 초대를 열어 모임을 미리 본다. 앞으로 일정은 수만 싣는다({@link TeamSchedules#openUpcomingCountsOf}). 잠그지 않는다 — 들어가기({@link JoinTeam})가 잠근 뒤 같은 규칙으로 다시 본다. */
public class ResolveTeamInvite {

    private final Teams teams;
    private final InviteLookup lookup;
    private final JoinGate gate;
    private final TeamSchedules schedules;
    private final Clock clock;

    public ResolveTeamInvite(
            Teams teams,
            TeamAllowances allowances,
            InviteCodeDigest digest,
            InviteCodeAttempts attempts,
            TeamSchedules schedules,
            Clock clock) {
        this(teams, allowances, digest, attempts, schedules, InviteBlocks.NONE, clock);
    }

    public ResolveTeamInvite(
            Teams teams,
            TeamAllowances allowances,
            InviteCodeDigest digest,
            InviteCodeAttempts attempts,
            TeamSchedules schedules,
            InviteBlocks blocks,
            Clock clock) {
        this.teams = teams;
        this.lookup = new InviteLookup(teams, digest, attempts);
        this.gate = new JoinGate(allowances, blocks);
        this.schedules = schedules;
        this.clock = clock;
    }

    /**
     * @throws TeamInviteNotFoundException 그런 토큰·코드가 없거나, 모임장이 나를 차단했다(404 — 차단을 드러내지 않는다). 그 밖에
     *     막힌 경우는 예외가 아니라 까닭을 싣는다
     * @throws TeamInviteCodeAttemptsException 코드를 너무 많이 틀렸다(429)
     */
    public TeamInvitePreview resolve(UUID userId, InviteKey key) {
        TeamInvite found = lookup.find(userId, key);
        TeamState state = teams.read(found.teamId()).orElseThrow(TeamInviteNotFoundException::new);
        TeamInvite invite = lookup.current(state, found);
        MyTeamState mine = MyTeamState.of(state, userId);
        if (mine == MyTeamState.NONE) {
            gate.hideFromBlockedByOwner(state, userId);
        }
        JoinBlockedReason blocked = mine == MyTeamState.NONE
                ? gate.blockedReason(state, invite, userId, clock.instant()).orElse(null)
                : null;
        Team team = state.team();
        return new TeamInvitePreview(
                team.id(),
                team.name(),
                team.description(),
                team.imageAssetId(),
                state.ownerId(),
                state.memberCount(),
                gate.seats(state),
                team.endsAt(),
                schedules.openUpcomingCountsOf(Set.of(team.id())).getOrDefault(team.id(), 0),
                team.joinPolicy(),
                mine,
                blocked);
    }
}

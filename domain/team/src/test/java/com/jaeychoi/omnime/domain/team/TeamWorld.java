package com.jaeychoi.omnime.domain.team;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.integration.RecordingTeamIntegrations;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RevokeTeamInvite;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.DeclineJoinRequest;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.ListTeamMembers;
import com.jaeychoi.omnime.domain.team.manage.PreviewLeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;

/** 모임 유스케이스를 인메모리 저장소·움직이는 시계·사람마다 다른 한도로 한데 묶는다. 시험은 이것으로 상황을 만든다. */
final class TeamWorld {

    static final Instant START = Instant.parse("2026-10-03T03:00:00Z");
    static final TeamAllowance FREE = new TeamAllowance(5, 10);

    final InMemoryTeams teams = new InMemoryTeams();
    final RecordingTeamSchedules schedules = new RecordingTeamSchedules();
    final RecordingTeamEvents events = new RecordingTeamEvents();
    final RecordingTeamIntegrations integrations = new RecordingTeamIntegrations();
    final MovingClock clock = new MovingClock(START);
    final Map<UUID, TeamAllowance> limits = new HashMap<>();
    final TeamAllowances allowances = userId -> limits.getOrDefault(userId, FREE);

    final CreateTeam create = new CreateTeam(teams, allowances, TeamFixtures.DIGEST, clock);
    final EditTeam edit = new EditTeam(teams, allowances, schedules, events, clock);
    final DeleteTeam delete = new DeleteTeam(teams, schedules, events, clock);
    final RestoreTeam restore = new RestoreTeam(teams, allowances, schedules, events, integrations, clock);
    final LeaveTeam leave = new LeaveTeam(teams, schedules, events, clock);
    final PreviewLeaveTeam previewLeave = new PreviewLeaveTeam(teams, schedules);
    final KickTeamMember kick = new KickTeamMember(teams, schedules, events, clock);
    final TransferTeamOwnership transfer = new TransferTeamOwnership(teams, events, integrations, clock);
    final ListTeamMembers members = new ListTeamMembers(teams);
    final GetTeamInvite getInvite = new GetTeamInvite(teams, allowances, clock);
    final RenewTeamInvite renew = new RenewTeamInvite(teams, allowances, TeamFixtures.DIGEST, clock);
    final RevokeTeamInvite revoke = new RevokeTeamInvite(teams, clock);
    final InMemoryInviteCodeAttempts codeAttempts = new InMemoryInviteCodeAttempts(10);
    final ResolveTeamInvite resolve =
            new ResolveTeamInvite(teams, allowances, TeamFixtures.DIGEST, codeAttempts, schedules, clock);
    final JoinTeam join = new JoinTeam(teams, allowances, TeamFixtures.DIGEST, codeAttempts, events, schedules, clock);
    final AcceptJoinRequest accept = new AcceptJoinRequest(teams, allowances, events, schedules, clock);
    final DeclineJoinRequest decline = new DeclineJoinRequest(teams, events, clock);
    final CancelJoinRequest cancel = new CancelJoinRequest(teams, clock);
    final GetTeam get = new GetTeam(teams, allowances, schedules);
    final ListMyTeams mine = new ListMyTeams(teams, allowances, schedules);
    final AdvanceTeamLifecycle lifecycle =
            new AdvanceTeamLifecycle(teams, schedules, events, integrations, Duration.ofDays(3), clock);

    CreatedTeam team(UUID owner, JoinPolicy joinPolicy) {
        return create.create(owner, TeamFixtures.draft(joinPolicy));
    }

    /** 지금 초대 토큰으로 들어간다. 들어갈 때마다 시계를 1분 움직여 들어온 차례가 갈리게 한다. */
    JoinedTeam joinWithToken(UUID userId, UUID teamId) {
        clock.advance(Duration.ofMinutes(1));
        String token =
                teams.read(teamId).orElseThrow().revealInvite().orElseThrow().token();
        return join.join(userId, InviteKey.token(token));
    }

    /** 끝나는 날을 거치지 않고 바로 끝남으로 바꾼다. 끝나는 날 작업 자체는 {@code TeamLifecycleTest}가 본다. */
    void archive(UUID teamId) {
        Team team = teams.team(teamId);
        teams.put(new Team(
                team.id(),
                team.name(),
                team.description(),
                team.imageAssetId(),
                team.color(),
                team.visibility(),
                team.joinPolicy(),
                team.endsAt(),
                team.endPolicy(),
                TeamStatus.ARCHIVED,
                clock.instant(),
                null,
                team.createdAt(),
                clock.instant(),
                team.version() + 1,
                team.moderatedHiddenAt(),
                team.deletedAt()));
    }

    static final class MovingClock extends Clock {

        private Instant now;

        MovingClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

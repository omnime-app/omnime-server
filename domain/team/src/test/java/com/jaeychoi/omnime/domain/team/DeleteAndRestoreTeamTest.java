package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.manage.RestoredTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamHasUpcomingSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamNotAloneException;
import com.jaeychoi.omnime.domain.team.manage.TeamNotRestorableException;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules.Detached;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

class DeleteAndRestoreTeamTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @Test
    void refusesToDeleteWhileUpcomingSchedulesRemain() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        UpcomingTeamSchedule retro = new UpcomingTeamSchedule(UUID.randomUUID(), "회고", Instant.now(), owner);
        world.schedules.upcoming(team, retro);

        assertThatThrownBy(() -> world.delete.delete(owner, team))
                .isInstanceOfSatisfying(
                        TeamHasUpcomingSchedulesException.class,
                        failure -> assertThat(failure.schedules()).containsExactly(retro));
        assertThat(world.teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    /** 나만 있는 모임일 때만 지우는 삭제 — Omni가 바로 만든 모임의 되돌리기. 멤버·신청은 잠근 뒤에 본다. */
    @Test
    void deletingIfAloneRefusesOnceSomeoneJoinedOrAsked() {
        UUID joined = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, joined);
        UUID asked = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(UUID.randomUUID(), asked);

        assertThatThrownBy(() -> world.delete.deleteIfAlone(owner, joined)).isInstanceOf(TeamNotAloneException.class);
        assertThatThrownBy(() -> world.delete.deleteIfAlone(owner, asked)).isInstanceOf(TeamNotAloneException.class);
        assertThat(world.teams.team(joined).status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(world.teams.team(asked).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    void deletingIfAloneDeletesATeamOfOne() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        assertThat(world.delete.deleteIfAlone(owner, team).status()).isEqualTo(TeamStatus.PENDING_DELETE);
    }

    @Test
    void deletingHidesTheTeamFromMembersDeclinesRequestsAndStopsCountingIt() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID applicant = UUID.randomUUID();
        UUID request = world.joinWithToken(applicant, team).requestId();
        world.accept.accept(owner, team, request);
        world.joinWithToken(member, team);

        Team deleted = world.delete.delete(owner, team);

        assertThat(deleted.status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(deleted.purgeAt()).isEqualTo(world.clock.instant().plus(Duration.ofDays(7)));
        assertThat(world.teams.requests(team))
                .extracting(r -> r.status())
                .containsExactly(JoinRequestStatus.ACCEPTED, JoinRequestStatus.DECLINED);
        assertThat(world.schedules.calls()).containsExactly("hide:" + team);
        assertThat(world.teams.teamCountOf(owner)).isZero();
        assertThat(world.teams.teamCountOf(applicant)).isZero();
        assertThatThrownBy(() -> world.members.list(applicant, team)).isInstanceOf(TeamNotFoundException.class);
        assertThat(world.members.list(owner, team)).hasSize(2);
    }

    @Test
    void restoresToActiveWithinSevenDaysAndShowsTheSchedulesAgain() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, team);
        world.delete.delete(owner, team);
        world.clock.advance(Duration.ofDays(7).minusSeconds(1));

        RestoredTeam restored = world.restore.restore(owner, team);

        assertThat(restored.team().status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(restored.team().purgeAt()).isNull();
        assertThat(restored.excludedMemberIds()).isEmpty();
        assertThat(world.teams.teamCountOf(member)).isEqualTo(1);
        assertThat(world.schedules.calls())
                .as("되살리면 모임 일정은 모임 상태로 다시 보인다 — 일정 쪽에 부를 것이 없다(재설계 PR-D)")
                .containsExactly("hide:" + team);
    }

    @Test
    void refusesToRestoreOnceSevenDaysHavePassedOrForAMember() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, team);
        world.delete.delete(owner, team);

        assertThatThrownBy(() -> world.restore.restore(member, team)).isInstanceOf(TeamNotFoundException.class);

        world.clock.advance(Duration.ofDays(7));
        assertThatThrownBy(() -> world.restore.restore(owner, team)).isInstanceOf(TeamNotRestorableException.class);
    }

    @Test
    void restoresAnArchivedTeamBackToArchived() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.archive(team);
        world.delete.delete(owner, team);

        assertThat(world.restore.restore(owner, team).team().status()).isEqualTo(TeamStatus.ARCHIVED);
    }

    /** 삭제 대기 동안 다른 모임에 들어가 한도가 찬 멤버은 돌아오지 않는다 — 나간 것처럼 정리되고 못 들어오는 사람으로 적지 않는다. */
    @Test
    void leavesOutMembersWhoWouldExceedTheirOwnLimitWithoutDenyingThem() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID stays = UUID.randomUUID();
        world.joinWithToken(member, team);
        world.joinWithToken(stays, team);
        world.limits.put(member, new TeamAllowance(1, 10));
        world.delete.delete(owner, team);
        world.joinWithToken(
                member, world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id());

        RestoredTeam restored = world.restore.restore(owner, team);

        assertThat(restored.excludedMemberIds()).containsExactly(member);
        assertThat(world.teams.members(team)).extracting(TeamMember::userId).containsExactly(owner, stays);
        assertThat(world.schedules.detached())
                .containsExactly(new Detached(team, member, ScheduleManagers.automatic()));
        assertThat(world.teams.denial(team, member, 1)).isEmpty();
        assertThat(world.teams.teamCountOf(member)).isEqualTo(1);
    }

    @Test
    void refusesToRestoreWhenTheOwnerIsAtTheLimit() {
        world.limits.put(owner, new TeamAllowance(1, 10));
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.delete.delete(owner, team);
        world.team(owner, JoinPolicy.AUTO);

        assertThatThrownBy(() -> world.restore.restore(owner, team)).isInstanceOf(PlanLimitExceededException.class);
        assertThat(world.teams.team(team).status()).isEqualTo(TeamStatus.PENDING_DELETE);
    }
}

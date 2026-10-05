package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.manage.LeavePreview;
import com.jaeychoi.omnime.domain.team.manage.LeftTeam;
import com.jaeychoi.omnime.domain.team.manage.OwnerCannotLeaveTeamException;
import com.jaeychoi.omnime.domain.team.manage.TeamManagerRequiredException;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules.Detached;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;

/** 나가기 세 갈래 — 멤버, 멤버이 남은 모임장, 혼자 남은 모임장. */
class LeaveTeamTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();
    private final UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

    @Test
    void aMemberMustPickAManagerForEachUpcomingScheduleTheyCreated() {
        world.joinWithToken(me, team);
        world.joinWithToken(friend, team);
        UUID retro = UUID.randomUUID();
        UUID dinner = UUID.randomUUID();
        ScheduleHandover retroHandover = new ScheduleHandover(retro, "회고", Instant.now(), List.of(friend));
        ScheduleHandover dinnerHandover = new ScheduleHandover(dinner, "저녁", Instant.now(), List.of(owner, friend));
        world.schedules.handovers(me, retroHandover, dinnerHandover);

        assertThatThrownBy(() -> world.leave.leave(me, team, Map.of(retro, owner)))
                .isInstanceOfSatisfying(TeamManagerRequiredException.class, failure -> assertThat(failure.handovers())
                        .containsExactly(retroHandover, dinnerHandover));
        assertThat(world.teams.read(team).orElseThrow().roleOf(me)).isPresent();
        assertThat(world.schedules.detached()).isEmpty();

        LeftTeam left = world.leave.leave(me, team, Map.of(retro, friend, dinner, owner));

        assertThat(left.teamDeleted()).isFalse();
        assertThat(left.managerBySchedule()).isEqualTo(Map.of(retro, friend, dinner, owner));
        assertThat(world.teams.read(team).orElseThrow().roleOf(me)).isEmpty();
        assertThat(world.schedules.detached())
                .containsExactly(new Detached(team, me, ScheduleManagers.chosen(Map.of(retro, friend, dinner, owner))));
        assertThat(world.teams.teamCountOf(me)).isZero();
    }

    @Test
    void theOwnerCannotLeaveWhileOthersRemain() {
        world.joinWithToken(me, team);

        assertThatThrownBy(() -> world.leave.leave(owner, team, Map.of()))
                .isInstanceOf(OwnerCannotLeaveTeamException.class);
    }

    @Test
    void aLoneOwnerLeavingDeletesTheTeamWithoutCheckingUpcomingSchedules() {
        UUID approval = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, approval);
        world.schedules.upcoming(approval, new UpcomingTeamSchedule(UUID.randomUUID(), "혼자 일정", Instant.now(), owner));

        LeftTeam left = world.leave.leave(owner, approval, Map.of());

        assertThat(left.teamDeleted()).isTrue();
        assertThat(left.team().status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(left.team().purgeAt()).isEqualTo(world.clock.instant().plus(Team.RESTORE_WINDOW));
        assertThat(world.teams.members(approval)).extracting(TeamMember::userId).containsExactly(owner);
        assertThat(world.teams.requests(approval))
                .extracting(request -> request.status())
                .containsExactly(JoinRequestStatus.DECLINED);
        assertThat(world.schedules.calls()).containsExactly("hide:" + approval);
    }

    @Test
    void strangersCannotLeave() {
        assertThatThrownBy(() -> world.leave.leave(me, team, Map.of())).isInstanceOf(TeamNotFoundException.class);
    }

    @Test
    void thePreviewFollowsTheSameBranchesWithoutChangingAnything() {
        world.joinWithToken(me, team);
        LeaveOutlook outlook = new LeaveOutlook(
                3, List.of(new ScheduleHandover(UUID.randomUUID(), "회고", Instant.now(), List.of(owner))), List.of(), 1);
        world.schedules.outlook(me, outlook);

        assertThat(world.previewLeave.preview(me, team)).isEqualTo(new LeavePreview(false, outlook));
        assertThatThrownBy(() -> world.previewLeave.preview(owner, team))
                .isInstanceOf(OwnerCannotLeaveTeamException.class);
        assertThatThrownBy(() -> world.previewLeave.preview(friend, team)).isInstanceOf(TeamNotFoundException.class);
        assertThat(world.teams.read(team).orElseThrow().roleOf(me)).isPresent();

        world.leave.leave(me, team, Map.of());

        assertThat(world.previewLeave.preview(owner, team)).isEqualTo(new LeavePreview(true, LeaveOutlook.none()));
    }
}

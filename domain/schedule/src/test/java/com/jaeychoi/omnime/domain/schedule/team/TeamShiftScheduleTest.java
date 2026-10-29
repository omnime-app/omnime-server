package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.meeting;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.team.handover.UpcomingSchedule;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleApplyNotAllowedException;

/**
 * 근무표가 만든 근무(근무표 서버 설계 4절 A) — 그 멤버가 주인인 그 사람 한 사람만의 모임 일정. 모임 일정 목록에 들지 않고, 앱의 고치기·지우기·
 * 신청이 닿지 않으며, 모임을 떠나면 함께 지워진다.
 */
class TeamShiftScheduleTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();
    private final UUID rosterId = UUID.randomUUID();

    @Test
    void aShiftBelongsToTheMemberAloneWithNoRequests() {
        Schedule shift = world.create.createShift(AMY, world.team, rosterId, meeting(TOMORROW));

        ScheduleTeam team = world.records.teamOf(shift.id()).orElseThrow();
        assertThat(shift.userId()).isEqualTo(AMY);
        assertThat(team.rosterId()).isEqualTo(rosterId);
        assertThat(team.isShift()).isTrue();
        assertThat(team.audience()).isEqualTo(TeamAudience.SELECTED);
        assertThat(team.categoryType()).isEqualTo(TeamCategoryType.PLAIN);
        assertThat(team.acceptsApplications()).isFalse();
        assertThat(world.records.requestsFor(shift.id())).isEmpty();
        assertThat(world.events.seen).isEmpty();
        assertThat(world.records.ofRoster(rosterId)).containsExactly(shift.id());
    }

    @Test
    void theMemberOnlyViewsTheShiftAndOthersCannotApply() {
        Schedule shift = world.create.createShift(AMY, world.team, rosterId, meeting(TOMORROW));

        ScheduleAccess mine = world.access.of(AMY, shift.id());
        assertThat(mine.isOwner()).isTrue();
        assertThat(mine.readOnly()).isTrue();
        assertThat(mine.teamPlace()).contains(MyPlace.CREATOR);
        assertThatThrownBy(() -> world.deleteOrLeave.delete(AMY, shift.id()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThatThrownBy(() -> world.access.of(BEN, shift.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> world.apply.apply(BEN, shift.id()))
                .isInstanceOfAny(ScheduleNotFoundException.class, TeamScheduleApplyNotAllowedException.class);
        assertThatThrownBy(() -> world.access.of(STRANGER, shift.id())).isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void shiftsStayOutOfTheTeamsScheduleListsEvenForTheOwner() {
        Schedule plain = world.plainToAll();
        world.create.createShift(AMY, world.team, rosterId, meeting(TOMORROW));

        for (UUID viewer : List.of(LEADER, AMY, BEN)) {
            assertThat(world.list
                            .list(viewer, world.team, TeamScheduleScope.UPCOMING, null, 20)
                            .content())
                    .extracting(row -> row.schedule().id())
                    .containsExactly(plain.id());
        }
        assertThat(world.records.inCalendarOf(AMY, List.of(world.team))).isEmpty();
    }

    @Test
    void shiftsDoNotBlockEndingTheTeamAndGoAwayWhenTheMemberLeaves() {
        Schedule shift = world.create.createShift(AMY, world.team, rosterId, meeting(TOMORROW));

        assertThat(world.upcoming.of(world.team))
                .extracting(UpcomingSchedule::scheduleId)
                .isEmpty();
        assertThat(world.upcoming.handoversOf(world.team, AMY)).isEmpty();

        world.detach.detach(world.team, AMY, Map.of());

        assertThat(world.schedules.findById(shift.id())).isEmpty();
    }

    @Test
    void someoneOutsideTheTeamGetsNoShift() {
        assertThatThrownBy(() -> world.create.createShift(STRANGER, world.team, rosterId, meeting(TOMORROW)))
                .isInstanceOf(TeamUnavailableException.class);
        assertThatThrownBy(() -> world.create.createShift(CREATOR, world.team, null, meeting(TOMORROW)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

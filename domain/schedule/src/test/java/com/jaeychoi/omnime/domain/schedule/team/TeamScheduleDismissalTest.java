package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleDismissNotAllowedException;

/** 관심 없음 — 신청할 수 있는 자리에서만 두고, 자리는 그대로이며, 신청하거나 모임을 떠나면 풀린다. */
class TeamScheduleDismissalTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    @Test
    void dismissesOnlyFromTheCanApplyPlaceAndKeepsThePlace() {
        Schedule review = world.selected(true, AMY);

        world.dismiss.dismiss(BEN, review.id());
        world.dismiss.dismiss(BEN, review.id());

        assertThat(world.records.dismissedAt(review.id(), BEN)).contains(NOW);
        assertThat(world.placeOf(BEN, review)).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(rowOf(BEN, review).dismissed()).isTrue();
        assertThat(rowOf(BEN, review).myPlace()).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(rowOf(LEADER, review).dismissed()).isFalse();
    }

    @Test
    void refusesToDismissFromAnyOtherPlace() {
        Schedule review = world.selected(true, AMY);
        Schedule closed = world.selected(false, AMY);

        assertThatThrownBy(() -> world.dismiss.dismiss(AMY, review.id()))
                .isInstanceOf(TeamScheduleDismissNotAllowedException.class);
        assertThatThrownBy(() -> world.dismiss.dismiss(CREATOR, review.id()))
                .isInstanceOf(TeamScheduleDismissNotAllowedException.class);
        world.apply.apply(BEN, review.id());
        assertThatThrownBy(() -> world.dismiss.dismiss(BEN, review.id()))
                .isInstanceOf(TeamScheduleDismissNotAllowedException.class);
        assertThatThrownBy(() -> world.dismiss.dismiss(LEADER, closed.id()))
                .isInstanceOf(TeamScheduleDismissNotAllowedException.class);
        assertThatThrownBy(() -> world.dismiss.dismiss(BEN, closed.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> world.dismiss.dismiss(STRANGER, review.id()))
                .isInstanceOf(ScheduleNotFoundException.class);
        Schedule anniversary =
                world.create.create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));
        assertThatThrownBy(() -> world.dismiss.dismiss(AMY, anniversary.id()))
                .isInstanceOf(TeamScheduleDismissNotAllowedException.class);
        assertThat(world.records.dismissedAt(review.id(), BEN)).isEmpty();
    }

    @Test
    void undismissingIsIdempotent() {
        Schedule review = world.selected(true, AMY);
        world.dismiss.dismiss(BEN, review.id());

        world.dismiss.undismiss(BEN, review.id());
        world.dismiss.undismiss(BEN, review.id());

        assertThat(world.records.dismissedAt(review.id(), BEN)).isEmpty();
        assertThat(rowOf(BEN, review).dismissed()).isFalse();
    }

    @Test
    void applyingClearsTheDismissalAndCancellingDoesNotBringItBack() {
        Schedule review = world.selected(true, AMY);
        world.dismiss.dismiss(BEN, review.id());

        world.apply.apply(BEN, review.id());

        assertThat(world.records.dismissedAt(review.id(), BEN)).isEmpty();
        assertThat(world.apply.cancel(BEN, review.id())).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(rowOf(BEN, review).dismissed()).isFalse();
    }

    @Test
    void leavingTheTeamClearsEveryDismissalInIt() {
        Schedule review = world.selected(true, AMY);
        Schedule party = world.selected(true, AMY);
        world.dismiss.dismiss(BEN, review.id());
        world.dismiss.dismiss(BEN, party.id());
        world.dismiss.dismiss(LEADER, review.id());

        world.detach.detach(world.team, BEN, Map.of());

        assertThat(world.records.dismissedAt(review.id(), BEN)).isEmpty();
        assertThat(world.records.dismissedAt(party.id(), BEN)).isEmpty();
        assertThat(world.records.dismissedAt(review.id(), LEADER)).contains(NOW);
    }

    private TeamScheduleRow rowOf(UUID userId, Schedule schedule) {
        List<TeamScheduleRow> rows = world.list.rowsOf(
                userId, List.of(world.schedules.findById(schedule.id()).orElseThrow()));
        return rows.getFirst();
    }
}

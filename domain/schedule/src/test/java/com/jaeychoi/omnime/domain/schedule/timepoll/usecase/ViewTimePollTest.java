package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_17;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.SEOUL;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slot;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.conflict.BusyInterval;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCellCount;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;

/** 투표 상세 — 누구에게 무엇을 보이나, 칸별 가능 수, 내 일정 빗금. */
class ViewTimePollTest {

    private final TimePollWorld world = new TimePollWorld();
    private final TimePoll poll = world.created();

    @Test
    void showsTheCreatorWhoIsLeftAndHowManyCanMakeEachCell() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 19, 0, 2)));
        world.answer.answer(BEN, poll.id(), TimePollReply.nothingWorks());

        TimePollView view = world.view.view(CREATOR, poll.id(), SEOUL);

        assertThat(view.creatorName()).isEqualTo("민지");
        assertThat(view.team().name()).isEqualTo("디자인팀");
        assertThat(view.answeredCount()).isEqualTo(3);
        assertThat(view.memberCount()).isEqualTo(4);
        assertThat(view.pending())
                .extracting(TimePollPerson::userId, TimePollPerson::name)
                .containsExactly(tuple(LEADER, "모임장"));
        assertThat(view.cellCounts())
                .extracting(TimePollCellCount::cell, TimePollCellCount::count)
                .containsExactly(
                        tuple(slot(OCT_15, 18, 0), 1),
                        tuple(slot(OCT_15, 18, 30), 1),
                        tuple(slot(OCT_15, 19, 0), 2),
                        tuple(slot(OCT_15, 19, 30), 2));
        assertThat(view.cellCounts().get(2).available())
                .extracting(TimePollPerson::name)
                .containsExactly("민지", "현우");
        assertThat(view.myCells()).containsExactlyElementsOf(slots(OCT_15, 18, 0, 4));
    }

    @Test
    void showsOtherMembersOnlyTheirOwnAnswer() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(List.of(slot(OCT_17, 21, 30))));

        TimePollView view = world.view.view(AMY, poll.id(), SEOUL);

        assertThat(view.me().answer()).isEqualTo(TimePollAnswer.AVAILABLE);
        assertThat(view.myCells()).containsExactly(slot(OCT_17, 21, 30));
        assertThat(view.pending()).isNull();
        assertThat(view.cellCounts()).isNull();
        assertThat(view.creatorName()).isEqualTo("민지");
        assertThatThrownBy(() -> world.view.view(STRANGER, poll.id(), SEOUL))
                .isInstanceOf(TimePollNotFoundException.class);
        assertThatThrownBy(() -> world.view.view(AMY, UUID.randomUUID(), SEOUL))
                .isInstanceOf(TimePollNotFoundException.class);
    }

    @Test
    void hatchesOnlyMyOwnSchedulesInsideTheCandidateDays() {
        Schedule dentist = mine(AMY, "치과", OffsetDateTime.parse("2026-10-16T19:00:00+09:00"), false);
        Schedule trip = mine(AMY, "여행", OffsetDateTime.parse("2026-10-17T00:00:00+09:00"), true);
        mine(AMY, "지난 일", OffsetDateTime.parse("2026-10-14T19:00:00+09:00"), false);
        mine(BEN, "남의 일정", OffsetDateTime.parse("2026-10-16T19:00:00+09:00"), false);

        List<BusyInterval> busy = world.view.view(AMY, poll.id(), SEOUL).myBusy();

        assertThat(busy)
                .extracting(
                        BusyInterval::scheduleId,
                        BusyInterval::title,
                        BusyInterval::startAt,
                        BusyInterval::endAt,
                        BusyInterval::allDay)
                .containsExactly(
                        tuple(
                                dentist.id(),
                                "치과",
                                OffsetDateTime.parse("2026-10-16T19:00:00+09:00"),
                                OffsetDateTime.parse("2026-10-16T20:00:00+09:00"),
                                false),
                        tuple(
                                trip.id(),
                                "여행",
                                OffsetDateTime.parse("2026-10-17T00:00:00+09:00"),
                                OffsetDateTime.parse("2026-10-18T00:00:00+09:00"),
                                true));
    }

    @Test
    void countsEachCellFromThePaintedCellsOnly() {
        List<TimePollMember> members = List.of(
                TimePollMember.asked(CREATOR, TimePollJoinedVia.CREATED),
                TimePollMember.asked(AMY, TimePollJoinedVia.ASKED));

        List<TimePollCellCount> counts = TimePollTally.of(
                poll,
                members,
                java.util.Map.of(
                        CREATOR, java.util.Set.of(slot(OCT_16, 21, 30)),
                        AMY, java.util.Set.of(slot(OCT_16, 21, 30), slot(OCT_15, 18, 0)),
                        STRANGER, java.util.Set.of(slot(OCT_15, 18, 0))),
                java.util.Map.of());

        assertThat(counts)
                .extracting(TimePollCellCount::cell, TimePollCellCount::count)
                .containsExactly(tuple(slot(OCT_15, 18, 0), 1), tuple(slot(OCT_16, 21, 30), 2));
    }

    private Schedule mine(UUID owner, String title, OffsetDateTime startAt, boolean allDay) {
        return world.schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        title,
                        null,
                        startAt,
                        allDay ? startAt.plusDays(1) : startAt.plusHours(1),
                        allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    @Test
    void recommendsTimesOnlyToTheCreatorOnceClosed() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        assertThat(world.view.view(CREATOR, poll.id(), SEOUL).recommendations()).isNull();

        world.close.close(CREATOR, poll.id());

        TimePollView owner = world.view.view(CREATOR, poll.id(), SEOUL);
        assertThat(owner.recommendations()).singleElement().satisfies(recommendation -> {
            assertThat(recommendation.block().start()).isEqualTo(slot(OCT_15, 18, 0));
            assertThat(recommendation.available())
                    .extracting(TimePollPerson::name)
                    .containsExactly("민지", "현우");
        });
        assertThat(world.view.view(AMY, poll.id(), SEOUL).recommendations()).isNull();
    }

    @Test
    void showsTheCreatorWhomTheyChoseSoTheyCanAskAgain() {
        TimePoll selected = world.create.create(
                CREATOR, world.team, evening().selected(AMY, BEN).build());
        world.apply.apply(LEADER, selected.id());

        assertThat(world.view.view(CREATOR, selected.id(), SEOUL).targets())
                .as("신청해 들어온 모임장은 빠진다")
                .extracting(TimePollPerson::userId, TimePollPerson::name)
                .containsExactly(tuple(AMY, "현우"), tuple(BEN, "서연"));
        assertThat(world.view.view(AMY, selected.id(), SEOUL).targets()).isNull();
        assertThat(world.view.view(LEADER, selected.id(), SEOUL).targets()).isNull();
        assertThat(world.view.view(CREATOR, poll.id(), SEOUL).targets())
                .as("멤버 모두에게 물었으면 빈 목록")
                .isEmpty();
    }

    @Test
    void leavesOutChosenMembersWhoHaveLeftTheTeam() {
        TimePoll selected = world.create.create(
                CREATOR, world.team, evening().selected(AMY, BEN).build());
        world.cancel.cancel(CREATOR, selected.id());
        world.teams.leave(world.team, BEN);

        assertThat(world.view.view(CREATOR, selected.id(), SEOUL).targets())
                .as("끝난 투표에는 나간 사람이 남아 있지만 폼에는 넣지 않는다")
                .extracting(TimePollPerson::userId)
                .containsExactly(AMY);
    }
}

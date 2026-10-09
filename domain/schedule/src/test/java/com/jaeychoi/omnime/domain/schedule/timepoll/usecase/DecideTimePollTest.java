package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_17;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 정하기(설계 4절 ④) — 가능 = 참여, 나머지 = 불참, 투표에서 옮기는 칸, 한 번만, 후보 안만, 만든 사람만. */
class DecideTimePollTest {

    private static final OffsetDateTime SIX_PM = OffsetDateTime.parse("2026-10-15T18:00:00+09:00");

    private final TimePollWorld world = new TimePollWorld();
    private final TimePoll poll = world.created();

    @Test
    void makesATeamScheduleWhereOnlyThoseWhoCanMakeAllOfItTakePart() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        world.answer.answer(BEN, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 3)));
        world.close.close(CREATOR, poll.id());

        Schedule created = world.decide.decide(CREATOR, poll.id(), SIX_PM, null);

        assertThat(created.title()).isEqualTo("회식");
        assertThat(created.startAt()).isEqualTo(SIX_PM);
        assertThat(created.endAt()).isEqualTo(SIX_PM.plusHours(2));
        assertThat(created.allDay()).isFalse();
        assertThat(created.location()).isEqualTo("강남역");
        assertThat(created.reminderMinutesBeforeList()).containsExactly(60);
        assertThat(world.records.teamOf(created.id()).orElseThrow().audience()).isEqualTo(TeamAudience.ALL);
        assertThat(placeOf(CREATOR, created)).contains(MyPlace.CREATOR);
        assertThat(placeOf(AMY, created)).contains(MyPlace.PARTICIPANT);
        assertThat(placeOf(BEN, created)).contains(MyPlace.DECLINED);
        assertThat(placeOf(LEADER, created)).contains(MyPlace.DECLINED);
        assertThat(world.records.requestsFor(created.id()))
                .extracting(
                        TeamScheduleRequest::userId,
                        TeamScheduleRequest::kind,
                        TeamScheduleRequest::status,
                        TeamScheduleRequest::decidedBy)
                .containsExactlyInAnyOrder(
                        tuple(LEADER, TeamRequestKind.INVITE, TeamRequestStatus.DECLINED, null),
                        tuple(AMY, TeamRequestKind.INVITE, TeamRequestStatus.ACCEPTED, null),
                        tuple(BEN, TeamRequestKind.INVITE, TeamRequestStatus.DECLINED, null));
        TimePoll decided = world.polls.find(poll.id()).orElseThrow();
        assertThat(decided.status()).isEqualTo(TimePollStatus.DECIDED);
        assertThat(decided.scheduleId()).isEqualTo(created.id());
        assertThat(decided.decidedAt()).isEqualTo(NOW);
        assertThat(world.events.seen)
                .contains("decided " + CREATOR, "decided " + LEADER, "decided " + AMY, "decided " + BEN);
    }

    /** 만들 일정의 참여자 편집은 정할 때 고른다 — 비우면 꺼짐이라 바로 참여한 사람도 체크만 한다. */
    @Test
    void decidesWhetherParticipantsMayEditTheScheduleItMakes() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        world.close.close(CREATOR, poll.id());

        Schedule closed = world.decide.decide(CREATOR, poll.id(), SIX_PM, null);

        assertThat(world.records.teamOf(closed.id()).orElseThrow().participantsCanEdit())
                .isFalse();
        assertThat(world.access.of(AMY, closed.id()).canEdit()).isFalse();

        TimePoll another = world.created();
        world.answer.answer(AMY, another.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        world.close.close(CREATOR, another.id());

        Schedule open = world.decide.decide(CREATOR, another.id(), SIX_PM, null, true);

        assertThat(world.records.teamOf(open.id()).orElseThrow().participantsCanEdit())
                .isTrue();
        assertThat(world.access.of(AMY, open.id()).canEdit()).isTrue();
    }

    @Test
    void makesAWholeDayScheduleFromTheFirstDayForTheDurationInDays() {
        TimePoll days = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .range(OCT_15, OCT_17)
                        .days(2, TimePollReply.of(List.of(TimePollCell.day(OCT_16), TimePollCell.day(OCT_17))))
                        .selected(AMY)
                        .build());
        world.answer.answer(AMY, days.id(), TimePollReply.nothingWorks());

        Schedule created = world.decide.decide(CREATOR, days.id(), null, OCT_16);

        assertThat(created.allDay()).isTrue();
        assertThat(created.startAt()).isEqualTo(OffsetDateTime.parse("2026-10-16T00:00:00+09:00"));
        assertThat(created.endAt()).isEqualTo(OffsetDateTime.parse("2026-10-18T00:00:00+09:00"));
        assertThat(placeOf(AMY, created)).contains(MyPlace.DECLINED);
        assertThat(world.records.teamOf(created.id()).orElseThrow().audience()).isEqualTo(TeamAudience.SELECTED);
    }

    @Test
    void decidesOnlyOnce() {
        world.close.close(CREATOR, poll.id());
        world.decide.decide(CREATOR, poll.id(), SIX_PM, null);

        assertThatThrownBy(() -> world.decide.decide(CREATOR, poll.id(), SIX_PM, null))
                .isInstanceOf(TimePollAlreadyDecidedException.class);
        assertThatThrownBy(() -> world.cancel.cancel(CREATOR, poll.id()))
                .isInstanceOf(TimePollAlreadyDecidedException.class);
    }

    @Test
    void waitsUntilThePollIsClosed() {
        assertThatThrownBy(() -> world.decide.decide(CREATOR, poll.id(), SIX_PM, null))
                .isInstanceOf(TimePollNotClosedException.class);

        world.cancel.cancel(CREATOR, poll.id());
        assertThatThrownBy(() -> world.decide.decide(CREATOR, poll.id(), SIX_PM, null))
                .isInstanceOf(TimePollClosedException.class);
    }

    @Test
    void refusesAStartOutsideTheCandidates() {
        world.close.close(CREATOR, poll.id());

        assertOutside(SIX_PM.plusHours(3), null);
        assertOutside(SIX_PM.plusMinutes(15), null);
        assertOutside(SIX_PM.minusDays(1), null);
        assertOutside(null, OCT_15);
        assertOutside(SIX_PM, OCT_15);
        assertOutside(null, null);
        assertThat(world.polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CLOSED);
    }

    @Test
    void onlyTheCreatorDecides() {
        world.close.close(CREATOR, poll.id());

        assertThatThrownBy(() -> world.decide.decide(AMY, poll.id(), SIX_PM, null))
                .isInstanceOf(TimePollNotOwnerException.class);
        assertThatThrownBy(() -> world.decide.decide(STRANGER, poll.id(), SIX_PM, null))
                .isInstanceOf(TimePollNotFoundException.class);
        assertThatThrownBy(() -> world.decide.decide(CREATOR, UUID.randomUUID(), SIX_PM, null))
                .isInstanceOf(TimePollNotFoundException.class);
    }

    @Test
    void dropsSelectedPeopleWhoHaveSinceLeftTheTeam() {
        TimePoll selected = world.create.create(
                CREATOR, world.team, evening().selected(AMY, BEN).build());
        world.answer.answer(AMY, selected.id(), TimePollReply.of(slots(OCT_16, 18, 0, 4)));
        world.close.close(CREATOR, selected.id());
        world.teams.leave(world.team, BEN);

        Schedule created = world.decide.decide(CREATOR, selected.id(), SIX_PM.plusDays(1), null);

        assertThat(world.records.requestsFor(created.id()))
                .extracting(TeamScheduleRequest::userId)
                .containsExactly(AMY);
        assertThat(placeOf(AMY, created)).contains(MyPlace.PARTICIPANT);
    }

    @Test
    void decidesInOneTransaction() throws NoSuchMethodException {
        Method decide =
                DecideTimePoll.class.getMethod("decide", UUID.class, UUID.class, OffsetDateTime.class, LocalDate.class);

        assertThat(decide.isAnnotationPresent(Transactional.class)).isTrue();
    }

    private void assertOutside(OffsetDateTime startAt, LocalDate startDay) {
        assertThatThrownBy(() -> world.decide.decide(CREATOR, poll.id(), startAt, startDay))
                .isInstanceOfSatisfying(InvalidTimePollException.class, invalid -> assertThat(invalid.reason())
                        .isEqualTo(InvalidTimePollException.Reason.DECISION_OUTSIDE));
    }

    private Optional<MyPlace> placeOf(UUID userId, Schedule schedule) {
        return world.access.of(userId, schedule.id()).teamPlace();
    }
}

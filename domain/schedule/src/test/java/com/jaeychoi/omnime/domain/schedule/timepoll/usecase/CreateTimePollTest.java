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
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.create.InvalidTeamScheduleException;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 시간 투표 만들기(설계 4절 ①) — 누구에게 묻나, 무엇을 받지 않나, 마감 기본값, 만든 사람의 답, 혼자면 바로 마감. */
class CreateTimePollTest {

    private final TimePollWorld world = new TimePollWorld();

    @Test
    void asksEveryCurrentMemberAndKeepsTheCreatorsAnswer() {
        TimePoll poll = world.created();

        assertThat(poll.status()).isEqualTo(TimePollStatus.OPEN);
        assertThat(poll.applyOpen()).isTrue();
        assertThat(world.polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId, TimePollMember::joinedVia, TimePollMember::answer)
                .containsExactly(
                        tuple(CREATOR, TimePollJoinedVia.CREATED, TimePollAnswer.AVAILABLE),
                        tuple(LEADER, TimePollJoinedVia.ASKED, TimePollAnswer.PENDING),
                        tuple(AMY, TimePollJoinedVia.ASKED, TimePollAnswer.PENDING),
                        tuple(BEN, TimePollJoinedVia.ASKED, TimePollAnswer.PENDING));
        assertThat(world.polls.cellsOf(poll.id()).get(CREATOR)).hasSize(4).contains(slot(OCT_15, 18, 0));
        assertThat(world.events.seen).containsExactly("asked " + LEADER, "asked " + AMY, "asked " + BEN);
    }

    @Test
    void asksOnlyTheChosenMembersAndTheCreator() {
        TimePoll poll =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());

        assertThat(poll.applyOpen()).isTrue();
        assertThat(world.polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .containsExactly(CREATOR, AMY);
        assertThat(world.events.seen).containsExactly("asked " + AMY);
    }

    @Test
    void refusesBadTargetsLikeTeamSchedules() {
        assertThatThrownBy(() -> world.create.create(
                        CREATOR, world.team, evening().selected().build()))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGETS_EMPTY));
        assertThatThrownBy(() -> world.create.create(
                        CREATOR, world.team, evening().selected(STRANGER).build()))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGET_NOT_A_MEMBER));
    }

    @Test
    void closesAtOnceWhenTheCreatorIsTheOnlyOneAsked() {
        UUID alone = world.teams.team("혼자", CREATOR);

        TimePoll poll = world.create.create(CREATOR, alone, evening().build());

        assertThat(poll.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(poll.closeReason()).isEqualTo(TimePollCloseReason.ALL_ANSWERED);
        assertThat(poll.closedAt()).isEqualTo(NOW);
        assertThat(world.polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void defaultsTheDeadlineToNinePmTheEveningBeforeTheFirstDay() {
        TimePoll poll = world.created();

        assertThat(poll.deadlineAt()).isEqualTo(Instant.parse("2026-10-14T12:00:00Z"));
    }

    @Test
    void refusesADeadlineThatIsPastOrNotBeforeTheFirstCandidate() {
        assertInvalid(evening().deadline(NOW), InvalidTimePollException.Reason.DEADLINE_INVALID);
        // 첫 후보는 15일 오후 6시(09:00Z)다 — 그 순간도 받지 않는다.
        assertInvalid(
                evening().deadline(Instant.parse("2026-10-15T09:00:00Z")),
                InvalidTimePollException.Reason.DEADLINE_INVALID);
        // 내일이 첫날이면 기본 마감(오늘 오후 9시)은 아직 오지 않아 받는다.
        TimePoll tomorrow = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(LocalDate.of(2026, 10, 7))
                        .answer(TimePollReply.nothingWorks())
                        .build());
        assertThat(tomorrow.deadlineAt()).isEqualTo(Instant.parse("2026-10-06T12:00:00Z"));
    }

    @Test
    void fallsBackToAnHourBeforeTheFirstCandidateWhenTheDefaultHasPassed() {
        // 지금은 6일 정오(KST). 오늘이 첫날이면 기본 마감(어제 오후 9시)이 지났다 — 첫 후보(오후 6시) 한 시간 전인 오후 5시로.
        TimePoll today = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(LocalDate.of(2026, 10, 6))
                        .answer(TimePollReply.nothingWorks())
                        .build());
        assertThat(today.deadlineAt()).isEqualTo(Instant.parse("2026-10-06T08:00:00Z"));
    }

    @Test
    void takesOnlyPlainAndItinerary() {
        assertInvalid(evening().type(TeamCategoryType.TODO), InvalidTimePollException.Reason.CATEGORY);
        assertInvalid(evening().type(TeamCategoryType.CHALLENGE), InvalidTimePollException.Reason.CATEGORY);
        assertInvalid(evening().type(TeamCategoryType.ANNIVERSARY), InvalidTimePollException.Reason.CATEGORY);

        assertThat(world.create
                        .create(
                                CREATOR,
                                world.team,
                                evening().type(TeamCategoryType.ITINERARY).build())
                        .categoryType())
                .isEqualTo(TeamCategoryType.ITINERARY);
    }

    @Test
    void takesUpToTwentyEightDays() {
        LocalDate[] twentyNine =
                IntStream.range(0, 29).mapToObj(OCT_15::plusDays).toArray(LocalDate[]::new);
        assertInvalid(evening().dates(twentyNine), InvalidTimePollException.Reason.RANGE_TOO_LONG);
        assertInvalid(evening().range(OCT_15, OCT_15.plusDays(28)), InvalidTimePollException.Reason.RANGE_TOO_LONG);

        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening().range(OCT_15, OCT_15.plusDays(27)).build());

        assertThat(poll.days()).hasSize(28);
        assertThat(poll.dates()).isEmpty();
    }

    @Test
    void refusesMissingPastOrBackwardDates() {
        assertInvalid(evening().dates(), InvalidTimePollException.Reason.DATES_INVALID);
        assertInvalid(
                evening().dates(LocalDate.of(2026, 10, 5), OCT_15), InvalidTimePollException.Reason.DATES_INVALID);
        assertInvalid(evening().range(OCT_16, OCT_15), InvalidTimePollException.Reason.DATES_INVALID);
        assertInvalid(evening().range(OCT_15, null), InvalidTimePollException.Reason.DATES_INVALID);
    }

    @Test
    void keepsTheWindowOnHalfHoursAndTheDurationInsideIt() {
        assertInvalid(
                evening().window(LocalTime.of(18, 15), LocalTime.of(22, 0), 120),
                InvalidTimePollException.Reason.INVALID_WINDOW);
        assertInvalid(
                evening().window(LocalTime.of(22, 0), LocalTime.of(18, 0), 120),
                InvalidTimePollException.Reason.INVALID_WINDOW);
        assertInvalid(
                evening().window(LocalTime.of(18, 0), LocalTime.of(22, 0), 270),
                InvalidTimePollException.Reason.INVALID_WINDOW);
        assertInvalid(
                evening().window(LocalTime.of(18, 0), LocalTime.of(22, 0), 45),
                InvalidTimePollException.Reason.INVALID_WINDOW);
        assertInvalid(
                evening().window(LocalTime.of(18, 0), LocalTime.of(22, 0), null),
                InvalidTimePollException.Reason.INVALID_WINDOW);

        TimePoll untilMidnight = world.create.create(
                CREATOR,
                world.team,
                evening().window(LocalTime.of(18, 0), LocalTime.MIDNIGHT, 360).build());
        assertThat(untilMidnight.windowMinutes()).isEqualTo(360);
        assertThat(untilMidnight.offers(slot(OCT_15, 23, 30))).isTrue();
    }

    @Test
    void needsThatManyDaysInARowForADayPoll() {
        assertInvalid(
                evening().dates(OCT_15, OCT_17).days(2, TimePollReply.of(List.of(TimePollCell.day(OCT_15)))),
                InvalidTimePollException.Reason.INVALID_WINDOW);
        assertInvalid(
                evening().days(0, TimePollReply.of(List.of(TimePollCell.day(OCT_15)))),
                InvalidTimePollException.Reason.INVALID_WINDOW);

        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(OCT_15, OCT_16, LocalDate.of(2026, 10, 20))
                        .days(2, TimePollReply.of(List.of(TimePollCell.day(OCT_16))))
                        .build());

        assertThat(poll.windowStart()).isNull();
        assertThat(poll.durationMinutes()).isNull();
        assertThat(poll.firstStart()).isEqualTo(Instant.parse("2026-10-14T15:00:00Z"));
        assertThat(poll.candidates())
                .containsExactly(
                        TimePollCell.day(OCT_15),
                        TimePollCell.day(OCT_16),
                        TimePollCell.day(LocalDate.of(2026, 10, 20)));
    }

    @Test
    void needsTheCreatorsAnswer() {
        assertInvalid(evening().answer(null), InvalidTimePollException.Reason.CREATOR_ANSWER_REQUIRED);
        assertInvalid(
                evening().answer(TimePollReply.of(List.of())), InvalidTimePollException.Reason.CREATOR_ANSWER_REQUIRED);
        assertInvalid(
                evening().answer(TimePollReply.of(List.of(slot(OCT_15, 22, 0)))),
                InvalidTimePollException.Reason.CELL_OUTSIDE);

        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening().answer(TimePollReply.nothingWorks()).build());

        assertThat(world.polls.membersOf(poll.id()).getFirst().answer()).isEqualTo(TimePollAnswer.NONE);
        assertThat(world.polls.cellsOf(poll.id())).isEmpty();
    }

    @Test
    void refusesStrangersEndedTeamsAndDaysAfterTheTeamEnds() {
        assertThatThrownBy(() ->
                        world.create.create(STRANGER, world.team, evening().build()))
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.NOT_FOUND));
        world.teams.endsAt(world.team, Instant.parse("2026-10-16T00:00:00Z"));
        assertThatThrownBy(() -> world.created()).isInstanceOf(TeamScheduleAfterEndException.class);
        world.teams.changeStatus(world.team, TeamLifecycle.ARCHIVED);
        assertThatThrownBy(() -> world.created())
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.ENDED));
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void createsInOneTransaction() throws NoSuchMethodException {
        Method create = CreateTimePoll.class.getMethod("create", UUID.class, UUID.class, NewTimePoll.class);

        assertThat(create.isAnnotationPresent(Transactional.class)).isTrue();
    }

    private void assertInvalid(TimePollWorld.Draft draft, InvalidTimePollException.Reason reason) {
        assertThatThrownBy(() -> world.create.create(CREATOR, world.team, draft.build()))
                .isInstanceOfSatisfying(InvalidTimePollException.class, e -> assertThat(e.reason())
                        .isEqualTo(reason));
    }
}

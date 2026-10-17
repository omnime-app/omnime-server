package com.jaeychoi.omnime.app.api.config;

import static com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.cellOf;
import static com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.span;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Change;
import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Fields;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator.Occurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * {@link ProposalScheduleMutatorMatrixTest}의 표 밖 모양 — 반복 계열(모든 회차 / 이번 회차만), 기념일, 여러 칸을 함께 바꾸는 변경, 여러
 * 대상, 함께 편집하는 사람, 다른 시간대의 일정. 결과는 서울 벽시계로 적고({@code "09-28 13:00~09-28 14:00"}, 종일이면 {@code 종일}),
 * 규칙이 말하지 않던 모양은 2026-09-29 기획에서 모두 정했다(주석의 "결정 N"). 제안 때 묻는 모양은 {@code ProposalChangeCheckTest}가
 * 본다.
 *
 * <p>반복 계열은 9/21(월) 첫 회차의 매주다. 회차는 9/21, 9/28, 10/5 … 이고, "이번 회차만"은 9/28 회차를 바꾼다.
 */
class ProposalScheduleMutatorShapesTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate FIRST = LocalDate.of(2026, 9, 21);
    private static final LocalDate THIS = LocalDate.of(2026, 9, 28);
    private static final LocalDate NEXT = LocalDate.of(2026, 10, 5);
    private static final UUID TRIP_CATEGORY = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);

    {
        // 계열 저장이 회차 예외를 정리하는 일 — 실제 저장소는 저장과 같은 트랜잭션에서 한다.
        schedules.followUpdatesWith((before, after) -> overrides.reconcile(before, after, SEOUL));
    }

    private final ProposalScheduleMutator mutator = mutatorWith(new UpdateSchedule(
            schedules, InMemoryScheduleCategoryOwnership.allowingAll(), userId -> Set.of(TRIP_CATEGORY)));

    private ProposalScheduleMutator mutatorWith(UpdateSchedule updateSchedule) {
        return new ProposalScheduleMutator(
                new GetSchedule(schedules),
                updateSchedule,
                new DeleteSchedule(schedules),
                null,
                null,
                overrides,
                new ReviseOccurrence(overrides),
                new CancelOccurrence(overrides),
                userId -> SEOUL,
                java.time.Clock.systemUTC(),
                sharing.access(),
                sharing.update(),
                sharing.edit(),
                sharing.courseEditor());
    }

    // ================================================================ 반복 — 모든 회차

    /** 계열에 "1시로" — 첫 회차부터 모든 회차가 1시~2시다. 규칙(시각만 → 날짜를 지킨다, 길이를 지킨다). */
    @Test
    void seriesClockMovesEveryOccurrence() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-21 13:00~09-21 14:00");
        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
        assertThat(occurrence(weekly, NEXT)).isEqualTo("10-05 13:00~10-05 14:00");
    }

    /**
     * 따로 옮겨 둔 회차(9/28 → 9/29 14~16시)는 계열의 "1시로"를 따르지 않고 제자리에 남는다 — 따로 옮긴 것은 사용자가 정한 것이다(결정
     * 10, 앱의 "모든 회차" 수정과 같다).
     */
    @Test
    void seriesClockLeavesAnIndividuallyMovedOccurrenceWhereItWas() {
        Schedule weekly = weeklyTimed();
        moveThisOccurrenceToTuesdayAfternoon(weekly);

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), all());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-29 14:00~09-29 16:00");
        assertThat(occurrence(weekly, NEXT)).isEqualTo("10-05 13:00~10-05 14:00");
    }

    /**
     * 계열을 "이틀 미뤄"는 첫 회차(월)를 수요일로 옮기고, 요일을 적지 않은 매주는 시작 요일을 따르므로 모든 회차가 수요일이 된다
     * (결정 9 — 계열 전체가 요일째 옮겨 간다).
     */
    @Test
    void seriesDayShiftMovesTheWeekdayOfEveryOccurrence() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-23 10:00~09-23 11:00");
        assertThat(occurrence(weekly, THIS)).isEqualTo("없음");
        assertThat(occurrence(weekly, THIS.plusDays(2))).isEqualTo("09-30 10:00~09-30 11:00");
    }

    /**
     * 요일을 적어 둔 매주(월)를 "이틀 미뤄"면 요일 목록도 이틀 옮긴다(월 → 수, 결정 9). 고치기 전에는 첫 회차만 수요일로 가고 나머지는
     * 월요일에 남았다.
     */
    @Test
    void seriesDayShiftAlsoShiftsAnExplicitWeekdayList() {
        Schedule weekly = schedules.given(Schedule.create(OWNER, weeklyInput(false, List.of(1))));

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-23 10:00~09-23 11:00");
        assertThat(saved(weekly).recurrenceWeekdays()).containsExactly(3);
        assertThat(occurrence(weekly, THIS)).isEqualTo("없음");
        assertThat(occurrence(weekly, THIS.plusDays(2))).isEqualTo("09-30 10:00~09-30 11:00");
    }

    /** 월·수 매주를 "이틀 미뤄" — 수·금이 된다. 요일마다 제 날에서 이틀이다(차례는 다시 맞춘다). */
    @Test
    void seriesDayShiftMovesEveryListedWeekday() {
        Schedule weekly = schedules.given(Schedule.create(OWNER, weeklyInput(false, List.of(1, 3))));

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), weekly.id(), all());

        assertThat(saved(weekly).recurrenceWeekdays()).containsExactly(3, 5);
        assertThat(onDays(weekly, THIS, THIS.plusDays(7)))
                .containsExactly("09-30 10:00~09-30 11:00", "10-02 10:00~10-02 11:00");
    }

    /**
     * 계열을 요일째 옮기면 9/28(월) 회차에 걸어 둔 예외(9/29 14~16시로 옮김)도 같은 날 수만큼 따라간다 — 키는 9/30(수), 옮긴 시각은
     * 10/1 14~16시(결정 9). 고치기 전에는 키가 더는 회차가 아니라 예외가 사라지고 그 회차가 원래 자리로 돌아왔다.
     */
    @Test
    void seriesDayShiftTakesAnIndividuallyMovedOccurrenceAlong() {
        Schedule weekly = weeklyTimed();
        moveThisOccurrenceToTuesdayAfternoon(weekly);

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), weekly.id(), all());

        assertThat(occurrence(weekly, THIS.plusDays(2))).isEqualTo("10-01 14:00~10-01 16:00");
        assertThat(onDays(weekly, THIS, THIS.plusDays(4))).containsExactly("10-01 14:00~10-01 16:00");
    }

    /** 지운 회차도 따라간다 — 9/28을 지워 둔 매주를 이틀 미루면 9/30이 지워진 회차다. */
    @Test
    void seriesDayShiftTakesACancelledOccurrenceAlong() {
        Schedule weekly = weeklyTimed();
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(THIS));

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), weekly.id(), all());

        assertThat(occurrence(weekly, THIS.plusDays(2))).isEqualTo("없음");
        assertThat(occurrence(weekly, NEXT.plusDays(2))).isEqualTo("10-07 10:00~10-07 11:00");
    }

    /** 매일 계열은 시작을 옮겨도 같은 날들이 회차라 예외가 제자리에 남는다 — 따라 옮기면 9/28에 옮겨 둔 것이 9/30의 것이 된다. */
    @Test
    void aDailySeriesDayShiftLeavesOverridesInPlace() {
        Schedule daily = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.DAILY, false, List.of())));
        moveThisOccurrenceToTuesdayAfternoon(daily);

        mutator.update(proposal(OWNER, Change.PLUS_2_DAYS.draft()), daily.id(), all());

        assertThat(occurrence(daily, THIS)).isEqualTo("09-29 14:00~09-29 16:00");
    }

    /** 계열을 "종일로" — 모든 회차가 그날 하루 종일이다. 규칙(종일로 가면 그날 하루). */
    @Test
    void seriesAllDayOnMakesEveryOccurrenceAllDay() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.ALL_DAY_ON.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-21 00:00~09-22 00:00 종일");
        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 00:00~09-29 00:00 종일");
    }

    /** 매주 종일 계열에 "1시로" — 계열 전체가 1시~2시 시각 있는 매주가 된다(결정 13, 반복 종일은 규칙대로 시간 일정). */
    @Test
    void seriesClockOnAWeeklyAllDaySeries() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-21 13:00~09-21 14:00");
        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
    }

    /** 매일 종일 계열에 "1시로" — 매일 1시~2시가 된다(결정 13). */
    @Test
    void seriesClockOnADailyAllDaySeries() {
        Schedule daily = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.DAILY, true, List.of())));

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), daily.id(), all());

        assertThat(occurrence(daily, LocalDate.of(2026, 9, 30))).isEqualTo("09-30 13:00~09-30 14:00");
    }

    /**
     * 매일 계열에 "10월 5일로"를 <b>모든 회차로</b> 반영하면 계열의 시작이 10/5로 가서 그 앞의 회차가 모두 사라진다. 그래서 반복 계열에
     * 날짜를 못 박은 변경은 제안 때 묻고({@code SERIES_DATE_FIXED}, 결정 11), 범위를 보내지 않은 수락은 이번 회차만이다
     * ({@code AcceptOccurrenceScopeTest}). 여기는 사용자가 모든 회차를 고른 경우다.
     */
    @Test
    void anAllScopeDateOnADailySeriesMovesTheSeriesStart() {
        Schedule daily = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.DAILY, true, List.of())));

        mutator.update(proposal(OWNER, Change.DATE.draft()), daily.id(), all());

        assertThat(series(daily)).isEqualTo("10-05 00:00~10-06 00:00 종일");
        assertThat(occurrence(daily, LocalDate.of(2026, 9, 30))).isEqualTo("없음");
    }

    /** 종일 계열에 분 이동은 거절이다. 규칙. */
    @Test
    void seriesMinuteShiftOnAnAllDaySeriesIsRefused() {
        Schedule weekly = weeklyAllDay();

        assertThatThrownBy(() -> mutator.update(proposal(OWNER, Change.PLUS_30_MIN.draft()), weekly.id(), all()))
                .isInstanceOf(AllDayTimeShiftException.class);
    }

    /** 종일 계열에 종일이라면서 시각도 온 변경 — 종일로 남고 시각을 버린다(ScheduleDraft#keptAllDay). */
    @Test
    void seriesAllDayOnWithAClockStaysWholeDays() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, Change.ALL_DAY_ON_CLOCK.draft()), weekly.id(), all());

        assertThat(series(weekly)).isEqualTo("09-21 00:00~09-22 00:00 종일");
    }

    /** 기념일(해마다 종일)의 날짜를 옮기면 해마다 그날이다. 반복은 남는다. 규칙(날짜만 → 길이를 지킨다). */
    @Test
    void anniversaryDateMovesTheYearlyDay() {
        Schedule birthday = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.YEARLY, true, List.of())));

        mutator.update(proposal(OWNER, date(LocalDate.of(2026, 9, 25))), birthday.id(), all());

        Schedule saved = saved(birthday);
        assertThat(cellOf(saved, SEOUL)).isEqualTo("09-25 00:00~09-26 00:00 종일");
        assertThat(saved.recurrence()).isEqualTo(ScheduleRecurrence.YEARLY);
    }

    /**
     * 기념일(해마다 종일)에 "1시로" — 시각은 버리고 종일로 남는다(결정 13, 제안 때 {@code ANNIVERSARY_TIME}으로 묻는다). 고치기 전에는
     * 해마다 1시~2시 시각 있는 일정이 됐다.
     */
    @Test
    void anAnniversaryClockKeepsItAllDay() {
        Schedule birthday = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.YEARLY, true, List.of())));

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), birthday.id(), all());

        Schedule saved = saved(birthday);
        assertThat(cellOf(saved, SEOUL)).isEqualTo("09-21 00:00~09-22 00:00 종일");
        assertThat(saved.recurrence()).isEqualTo(ScheduleRecurrence.YEARLY);
    }

    /** 기념일에 "25일 1시로" — 날짜는 옮기고 시각은 버린다(결정 13). */
    @Test
    void anAnniversaryDateAndClockMovesTheDayAndKeepsItAllDay() {
        Schedule birthday = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.YEARLY, true, List.of())));
        Fields fields = new Fields();
        fields.startAt = OffsetDateTime.parse("2026-09-25T13:00+09:00");

        mutator.update(proposal(OWNER, fields.draft()), birthday.id(), all());

        assertThat(cellOf(saved(birthday), SEOUL)).isEqualTo("09-25 00:00~09-26 00:00 종일");
    }

    /**
     * 반복을 바꾸는 변경은 <b>새 주기를 말했을 때만</b> 반복을 바꾼다(5-2, 분석의 "반복으로 바꾸기"). 주기 칸이 반복 없음({@code NONE})이면
     * "그대로"라 새 이름만 얹히고 일정의 반복은 그대로다. 반복을 없애는 변경은 없다.
     */
    @Test
    void anUpdateChangesTheRecurrenceOnlyWhenItNamesANewOne() {
        Schedule weekly = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.WEEKLY, false, List.of(1))));

        mutator.update(proposal(OWNER, renamedWith(DraftRecurrence.NONE, List.of())), weekly.id());

        assertThat(saved(weekly).title()).isEqualTo("수요 회의");
        assertThat(saved(weekly).recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
        assertThat(saved(weekly).recurrenceWeekdays()).containsExactly(1);

        Schedule once = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.NONE, false, List.of())));

        mutator.update(proposal(OWNER, renamedWith(DraftRecurrence.WEEKLY, List.of(3))), once.id());

        assertThat(saved(once).recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
        assertThat(saved(once).recurrenceWeekdays()).containsExactly(3);
    }

    private static ScheduleDraft renamedWith(DraftRecurrence recurrence, List<Integer> weekdays) {
        return new ScheduleDraft(
                "회의",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                recurrence,
                weekdays,
                null,
                null,
                null,
                "수요 회의",
                null);
    }

    // ================================================================ 반복 — 이번 회차만

    /** "이번 회차만 1시로" — 그 회차만 1시~2시, 다음 회차는 그대로. 규칙. */
    @Test
    void thisOnlyClockMovesThatOccurrence() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
        assertThat(occurrence(weekly, NEXT)).isEqualTo("10-05 10:00~10-05 11:00");
        assertThat(series(weekly)).isEqualTo("09-21 10:00~09-21 11:00");
    }

    /** 이미 옮긴 회차(9/29 14~16시)에 "1시로" — 그 회차의 지금 날짜·길이를 지킨다. 규칙(이번 회차만은 그 회차의 지금 모습). */
    @Test
    void thisOnlyClockOnAMovedOccurrenceKeepsItsDayAndLength() {
        Schedule weekly = weeklyTimed();
        moveThisOccurrenceToTuesdayAfternoon(weekly);

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-29 13:00~09-29 15:00");
    }

    /** "이번 회차만 종일로" — 그 회차의 날 하루. 규칙. */
    @Test
    void thisOnlyAllDayOnMakesThatOccurrenceAllDay() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.ALL_DAY_ON.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 00:00~09-29 00:00 종일");
        assertThat(occurrence(weekly, NEXT)).isEqualTo("10-05 10:00~10-05 11:00");
    }

    /** 옮긴 회차를 "종일로" — 옮긴 날(9/29) 하루. 규칙. */
    @Test
    void thisOnlyAllDayOnAMovedOccurrenceUsesItsCurrentDay() {
        Schedule weekly = weeklyTimed();
        moveThisOccurrenceToTuesdayAfternoon(weekly);

        mutator.update(proposal(OWNER, Change.ALL_DAY_ON.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-29 00:00~09-30 00:00 종일");
    }

    /** 종일 계열의 이번 회차만 "1시로" — 그 회차만 1시~2시 시각 있는 회차. 규칙(종일에 시각 → 풀리고 한 시간). */
    @Test
    void thisOnlyClockOnAnAllDayOccurrenceMakesItAnHour() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
        assertThat(occurrence(weekly, NEXT)).isEqualTo("10-05 00:00~10-06 00:00 종일");
    }

    /** 종일 회차에 종일이라면서 시각도 온 변경 — 종일로 남아 회차가 그대로다(예외가 남지 않는다). */
    @Test
    void thisOnlyAllDayOnWithAClockLeavesAnAllDayOccurrenceAsItWas() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, Change.ALL_DAY_ON_CLOCK.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 00:00~09-29 00:00 종일");
        assertThat(overrides.of(weekly.id()).isEmpty()).isTrue();
    }

    /** 종일 회차를 다른 날로 — 그날 하루 종일. 규칙. */
    @Test
    void thisOnlyDateOnAnAllDayOccurrence() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, date(LocalDate.of(2026, 9, 30))), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-30 00:00~10-01 00:00 종일");
    }

    /** 종일 회차를 시각 없이 "종일 말고" — 0시~1시. 몇 시인지 몰라 제안 때 묻는다({@code NO_TIME_GIVEN}, 결정 6). */
    @Test
    void thisOnlyAllDayOffWithoutAClockStartsAtMidnightForAnHour() {
        Schedule weekly = weeklyAllDay();

        mutator.update(proposal(OWNER, Change.ALL_DAY_OFF.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 00:00~09-28 01:00");
    }

    /**
     * 이번 회차를 다음 회차의 날(10/5)로 옮기면 그날 같은 시각에 두 회차가 겹친다. 막지는 않고 제안 때 알린다
     * ({@code OCCURRENCE_COLLIDES}, 결정 12).
     */
    @Test
    void thisOnlyDateOntoAnotherOccurrencesDayDoublesThatDay() {
        Schedule weekly = weeklyTimed();

        mutator.update(proposal(OWNER, Change.DATE.draft()), weekly.id(), thisOne());

        assertThat(onDays(weekly, NEXT, NEXT.plusDays(1)))
                .containsExactly("10-05 10:00~10-05 11:00", "10-05 10:00~10-05 11:00");
    }

    /** 매일 종일 계열의 하루만 "1시로" — 그날만 1시~2시, 다음 날은 종일. 규칙. */
    @Test
    void thisOnlyClockOnADailyAllDaySeries() {
        Schedule daily = schedules.given(Schedule.create(OWNER, input(ScheduleRecurrence.DAILY, true, List.of())));

        mutator.update(
                proposal(OWNER, Change.CLOCK.draft()), daily.id(), new Occurrence(true, LocalDate.of(2026, 9, 30)));

        assertThat(occurrence(daily, LocalDate.of(2026, 9, 30))).isEqualTo("09-30 13:00~09-30 14:00");
        assertThat(occurrence(daily, LocalDate.of(2026, 10, 1))).isEqualTo("10-01 00:00~10-02 00:00 종일");
    }

    /** 이번 회차만 새 이름 + "1시로" — 둘 다 그 회차의 것이다. 종류는 회차에 둘 수 없어 빠지고 시각은 반영된다. 규칙. */
    @Test
    void thisOnlyRenameAndCategoryTogetherWithAClock() {
        Schedule weekly = weeklyTimed();
        Fields fields = new Fields();
        fields.timeOfDay = LocalTime.of(13, 0);
        fields.newTitle = "분기 회의";
        fields.categoryId = UUID.randomUUID();

        mutator.update(proposal(OWNER, fields.draft()), weekly.id(), thisOne());

        ScheduleOccurrences occurrences = occurrences(weekly);
        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
        assertThat(occurrences.occurrenceOn(THIS).orElseThrow().title()).isEqualTo("분기 회의");
        assertThat(saved(weekly).categoryId()).isNull();
    }

    // ================================================================ 여러 칸을 함께

    /** 새 이름 + "1시로"(종일 하루) — 이름이 바뀌고 1시~2시다. 규칙. */
    @Test
    void renameWithAClockOnAnAllDaySchedule() {
        Schedule allDay = oneOff("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true);
        Fields fields = new Fields();
        fields.timeOfDay = LocalTime.of(13, 0);
        fields.newTitle = "스케일링";

        mutator.update(proposal(OWNER, fields.draft()), allDay.id());

        assertThat(cellOf(saved(allDay), SEOUL)).isEqualTo("09-30 13:00~09-30 14:00");
        assertThat(saved(allDay).title()).isEqualTo("스케일링");
    }

    /** 장소 + 날짜 — 장소가 바뀌고 날짜만 옮긴다. 규칙. */
    @Test
    void locationWithADate() {
        Schedule timed = oneOff("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false);
        Fields fields = new Fields();
        fields.date = LocalDate.of(2026, 10, 5);
        fields.location = "강남";

        mutator.update(proposal(OWNER, fields.draft()), timed.id());

        assertThat(cellOf(saved(timed), SEOUL)).isEqualTo("10-05 10:00~10-05 11:00");
        assertThat(saved(timed).location()).isEqualTo("강남");
    }

    /** 종류 + "1시로" — 종류가 바뀌고 시각도 바르게 옮긴다. 규칙. */
    @Test
    void categoryWithAClock() {
        Schedule timed = oneOff("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false);
        UUID study = UUID.randomUUID();
        Fields fields = new Fields();
        fields.timeOfDay = LocalTime.of(13, 0);
        fields.categoryId = study;

        mutator.update(proposal(OWNER, fields.draft()), timed.id());

        assertThat(cellOf(saved(timed), SEOUL)).isEqualTo("09-30 13:00~09-30 14:00");
        assertThat(saved(timed).categoryId()).isEqualTo(study);
    }

    /**
     * 여정 종류로 옮기면서 "1시로" — 여정은 하루 종일이라(Schedule#asItinerary) 시각은 버려지고 그날 종일이다. 규칙(여정 규칙). 카드는
     * 서버가 같은 계산으로 보낸 바뀐 뒤({@code targetAfter})를 그대로 그린다.
     */
    @Test
    void anItineraryCategoryFoldsAClockChangeIntoAWholeDay() {
        Schedule timed = oneOff("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false);
        Fields fields = new Fields();
        fields.timeOfDay = LocalTime.of(13, 0);
        fields.categoryId = TRIP_CATEGORY;

        mutator.update(proposal(OWNER, fields.draft()), timed.id());

        assertThat(cellOf(saved(timed), SEOUL)).isEqualTo("09-30 00:00~10-01 00:00 종일");
    }

    // ================================================================ 여러 대상

    /** "내일 일정 전부 하루 미뤄" — 대상마다 제 모양(시각·종일·여러 날·반복)을 지키며 하루씩 간다. 규칙. */
    @Test
    void aDayShiftOverMixedTargetsKeepsEachShape() {
        Schedule timed = oneOff("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false);
        Schedule allDay = oneOff("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true);
        Schedule allDays = oneOff("2026-09-30T00:00+09:00", "2026-10-03T00:00+09:00", true);
        Schedule overnight = oneOff("2026-09-30T22:00+09:00", "2026-10-01T01:00+09:00", false);
        Schedule weekly = weeklyTimed();
        Fields fields = new Fields();
        fields.dateShiftDays = 1;
        ScheduleProposal proposal = proposal(OWNER, fields.draft());

        for (Schedule target : List.of(timed, allDay, allDays, overnight)) {
            mutator.update(proposal, target.id());
        }
        mutator.update(proposal, weekly.id(), thisOne());

        assertThat(cellOf(saved(timed), SEOUL)).isEqualTo("10-01 10:00~10-01 11:00");
        assertThat(cellOf(saved(allDay), SEOUL)).isEqualTo("10-01 00:00~10-02 00:00 종일");
        assertThat(cellOf(saved(allDays), SEOUL)).isEqualTo("10-01 00:00~10-04 00:00 종일");
        assertThat(cellOf(saved(overnight), SEOUL)).isEqualTo("10-01 22:00~10-02 01:00");
        assertThat(occurrence(weekly, THIS)).isEqualTo("09-29 10:00~09-29 11:00");
    }

    /** "전부 1시로" — 시각 있는 일정은 1시~2시(길이 한 시간이라), 종일은 풀려 1시~2시. 규칙. */
    @Test
    void aClockOverMixedTargets() {
        Schedule twoHours = oneOff("2026-09-30T10:00+09:00", "2026-09-30T12:00+09:00", false);
        Schedule allDay = oneOff("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true);
        ScheduleProposal proposal = proposal(OWNER, Change.CLOCK.draft());

        mutator.update(proposal, twoHours.id());
        mutator.update(proposal, allDay.id());

        assertThat(cellOf(saved(twoHours), SEOUL)).isEqualTo("09-30 13:00~09-30 15:00");
        assertThat(cellOf(saved(allDay), SEOUL)).isEqualTo("09-30 13:00~09-30 14:00");
    }

    // ================================================================ 함께 편집하는 사람

    /** 함께 편집하는 사람이 종일 하루에 "1시로"를 수락해도 소유자와 같은 결과다. 규칙. */
    @Test
    void anEditorGetsTheSameResultAsTheOwner() {
        Schedule allDay = oneOff("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true);
        sharing.members().join(allDay.id(), EDITOR, ScheduleRole.EDITOR);

        mutator.update(proposal(EDITOR, Change.CLOCK.draft()), allDay.id());

        assertThat(cellOf(saved(allDay), SEOUL)).isEqualTo("09-30 13:00~09-30 14:00");
    }

    /** 함께 편집하는 사람의 이번 회차만 "1시로"(종일 계열)도 같다. 규칙. */
    @Test
    void anEditorsThisOnlyChangeMatchesTheOwners() {
        Schedule weekly = weeklyAllDay();
        sharing.members().join(weekly.id(), EDITOR, ScheduleRole.EDITOR);

        mutator.update(proposal(EDITOR, Change.CLOCK.draft()), weekly.id(), thisOne());

        assertThat(occurrence(weekly, THIS)).isEqualTo("09-28 13:00~09-28 14:00");
    }

    // ================================================================ 다른 시간대의 일정

    /**
     * 뉴욕 시간대로 잡은 일정(뉴욕 9/30 12:00 = 서울 10/1 01:00)을 서울 사용자가 "1시로" — <b>일정 자신의 시간대</b>의 1시(뉴욕 13:00)다
     * (ScheduleDraft#startMovedFrom, 결정 14). 카드는 기기 시간대로 계산하지 않고 바뀐 뒤({@code targetAfter})를 그린다.
     */
    @Test
    void aClockOnAnotherZonesScheduleIsReadInThatZone() {
        ZoneId newYork = ZoneId.of("America/New_York");
        Schedule noonInNewYork = schedules.given(Schedule.create(
                OWNER,
                new NewSchedule(
                        "통화",
                        null,
                        OffsetDateTime.parse("2026-09-30T16:00Z"),
                        OffsetDateTime.parse("2026-09-30T17:00Z"),
                        false,
                        "America/New_York",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));

        mutator.update(proposal(OWNER, Change.CLOCK.draft()), noonInNewYork.id());

        assertThat(cellOf(saved(noonInNewYork), newYork)).isEqualTo("09-30 13:00~09-30 14:00");
        assertThat(cellOf(saved(noonInNewYork), SEOUL)).isEqualTo("10-01 02:00~10-01 03:00");
    }

    /** 같은 일정에 "10월 5일로" — 뉴욕의 10/5 12:00(결정 14). */
    @Test
    void aDateOnAnotherZonesScheduleIsReadInThatZone() {
        ZoneId newYork = ZoneId.of("America/New_York");
        Schedule noonInNewYork = schedules.given(Schedule.create(
                OWNER,
                new NewSchedule(
                        "통화",
                        null,
                        OffsetDateTime.parse("2026-09-30T16:00Z"),
                        OffsetDateTime.parse("2026-09-30T17:00Z"),
                        false,
                        "America/New_York",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));

        mutator.update(proposal(OWNER, Change.DATE.draft()), noonInNewYork.id());

        assertThat(cellOf(saved(noonInNewYork), newYork)).isEqualTo("10-05 12:00~10-05 13:00");
    }

    // ================================================================ 돕는 것

    private Schedule weeklyTimed() {
        return schedules.given(Schedule.create(OWNER, weeklyInput(false, List.of())));
    }

    private Schedule weeklyAllDay() {
        return schedules.given(Schedule.create(OWNER, weeklyInput(true, List.of())));
    }

    private static NewSchedule weeklyInput(boolean allDay, List<Integer> weekdays) {
        return input(ScheduleRecurrence.WEEKLY, allDay, weekdays);
    }

    /** 9/21(월) 10~11시, 종일이면 9/21 하루. */
    private static NewSchedule input(ScheduleRecurrence recurrence, boolean allDay, List<Integer> weekdays) {
        OffsetDateTime start = allDay
                ? OffsetDateTime.parse("2026-09-21T00:00+09:00")
                : OffsetDateTime.parse("2026-09-21T10:00+09:00");
        return new NewSchedule(
                "주간 회의",
                null,
                start,
                allDay ? start.plusDays(1) : start.plusHours(1),
                allDay,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                recurrence,
                null,
                null,
                weekdays);
    }

    private Schedule oneOff(String startAt, String endAt, boolean allDay) {
        return schedules.given(Schedule.create(
                OWNER,
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse(startAt),
                        OffsetDateTime.parse(endAt),
                        allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    /** 9/28 회차를 9/29(화) 14~16시로 옮겨 둔다. */
    private void moveThisOccurrenceToTuesdayAfternoon(Schedule weekly) {
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        THIS,
                        OffsetDateTime.parse("2026-09-29T14:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T16:00+09:00"),
                        false,
                        null,
                        null));
    }

    private Schedule saved(Schedule schedule) {
        return schedules.findByIdAndUserId(schedule.id(), OWNER).orElseThrow();
    }

    private String series(Schedule schedule) {
        return cellOf(saved(schedule), SEOUL);
    }

    private ScheduleOccurrences occurrences(Schedule schedule) {
        return ScheduleOccurrences.of(saved(schedule), SEOUL, overrides.of(schedule.id()));
    }

    /** 그 원래 날짜의 회차(옮겼으면 옮긴 모습), 없으면 {@code "없음"}. */
    private String occurrence(Schedule schedule, LocalDate originalDate) {
        return occurrences(schedule)
                .occurrenceOn(originalDate)
                .map(found -> span(found.startAt(), found.endAt(), found.allDay(), SEOUL))
                .orElse("없음");
    }

    /** {@code from}부터 {@code to} 앞까지 달력에 보이는 회차들. */
    private List<String> onDays(Schedule schedule, LocalDate from, LocalDate to) {
        return occurrences(schedule)
                .within(
                        from.atStartOfDay(SEOUL).toOffsetDateTime(),
                        to.atStartOfDay(SEOUL).toOffsetDateTime())
                .stream()
                .map(found -> span(found.startAt(), found.endAt(), found.allDay(), SEOUL))
                .toList();
    }

    private static Occurrence all() {
        return new Occurrence(false, null);
    }

    private static Occurrence thisOne() {
        return new Occurrence(true, THIS);
    }

    private static ScheduleDraft date(LocalDate day) {
        Fields fields = new Fields();
        fields.date = day;
        return fields.draft();
    }

    private static ScheduleProposal proposal(UUID userId, ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        userId,
                        null,
                        ProposalType.UPDATE,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "바꿔줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}

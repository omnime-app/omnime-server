package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Change;
import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Fields;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 제안 때 변경이 대상에서 애매한지({@link ProposalChangeCheck}) — 반복 계열·기념일·여러 대상. 반복하지 않는 한 대상의 모든 모양은
 * {@link ProposalScheduleMutatorMatrixTest}의 표가 본다. 계열은 9/21(월) 첫 회차의 매주이고, 찾을 때 9/28 회차를 가리켰다.
 */
class ProposalChangeCheckTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate THIS = LocalDate.of(2026, 9, 28);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalChangeCheck check = new ProposalChangeCheck(
            sharing.access(),
            new GetSchedule(schedules),
            overrides,
            userId -> SEOUL,
            new ProposalChangePreview(ItineraryCategories.NONE));

    /** 매일 계열에 날짜를 못 박았고 범위를 말하지 않았다 — 이번 회차만인지 계열 전체인지 모른다(결정 11). */
    @Test
    void aFixedDateOnASeriesAsksForTheScope() {
        Schedule daily = series(ScheduleRecurrence.DAILY, true);

        assertThat(unclear(Change.DATE.draft(), daily, null)).contains(ChangeUnclearReason.SERIES_DATE_FIXED);
        assertThat(unclear(Change.START.draft(), daily, OccurrenceScope.ALL))
                .contains(ChangeUnclearReason.SERIES_DATE_FIXED);
    }

    /** 이번 회차만이라고 말했으면 범위는 정해졌다 — 날짜를 옮기는 회차가 다른 회차 날에 닿는지만 본다. */
    @Test
    void aFixedDateOnThisOccurrenceOnlyAsksOnlyWhenItLandsOnAnotherOccurrence() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, false);
        Fields tuesday = new Fields();
        tuesday.date = LocalDate.of(2026, 9, 29);

        assertThat(unclear(Change.DATE.draft(), weekly, OccurrenceScope.THIS))
                .as("10/5에는 다음 회차가 있다")
                .contains(ChangeUnclearReason.OCCURRENCE_COLLIDES);
        assertThat(unclear(tuesday.draft(), weekly, OccurrenceScope.THIS)).isEmpty();
    }

    /** 범위를 말하지 않은 상대 이동도 카드의 기본은 이번 회차만이라 겹침을 본다(결정 12). 전부라고 했으면 보지 않는다. */
    @Test
    void aWeekLongShiftOfThisOccurrenceCollides() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, false);
        Fields week = new Fields();
        week.dateShiftDays = 7;

        assertThat(unclear(week.draft(), weekly, null)).contains(ChangeUnclearReason.OCCURRENCE_COLLIDES);
        assertThat(unclear(week.draft(), weekly, OccurrenceScope.ALL)).isEmpty();
    }

    /** 기념일에 시각 — 종일로 남기고 묻는다(결정 13). 다른 반복 종일은 규칙대로라 묻지 않는다. */
    @Test
    void aClockOnAnAnniversaryAsksButNotOnAnotherAllDaySeries() {
        Schedule birthday = series(ScheduleRecurrence.YEARLY, true);
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, true);

        assertThat(unclear(Change.CLOCK.draft(), birthday, null, LocalDate.of(2027, 9, 21)))
                .contains(ChangeUnclearReason.ANNIVERSARY_TIME);
        assertThat(unclear(Change.CLOCK.draft(), weekly, null)).isEmpty();
    }

    /** 까닭이 둘이면 앞의 것 하나다 — 기념일에 날짜와 시각을 못 박으면 범위부터 묻는다. */
    @Test
    void theHigherReasonWinsOnOneTarget() {
        Schedule birthday = series(ScheduleRecurrence.YEARLY, true);

        assertThat(unclear(Change.START.draft(), birthday, null, LocalDate.of(2027, 9, 21)))
                .contains(ChangeUnclearReason.SERIES_DATE_FIXED);
    }

    /** 대상이 여럿이면 전부에서 모아 앞의 것 하나다. 애매하지 않은 대상은 끼지 않는다. */
    @Test
    void theHigherReasonWinsAcrossTargets() {
        Schedule timed = oneOff("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false);
        Schedule allDay = oneOff("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true);
        Schedule allDays = oneOff("2026-09-30T00:00+09:00", "2026-10-03T00:00+09:00", true);

        assertThat(check.unclearOf(OWNER, Change.ALL_DAY_OFF.draft(), List.of(timed.id(), allDay.id()), Map.of(), null))
                .contains(ChangeUnclearReason.NO_TIME_GIVEN);
        assertThat(check.unclearOf(OWNER, Change.CLOCK.draft(), List.of(timed.id(), allDay.id()), Map.of(), null))
                .as("종일 하루에 시각은 규칙대로다")
                .isEmpty();
        assertThat(check.unclearOf(OWNER, Change.CLOCK.draft(), List.of(allDay.id(), allDays.id()), Map.of(), null))
                .contains(ChangeUnclearReason.MULTI_DAY_ALL_DAY_TIME);
    }

    /** 지워진 대상은 건너뛴다 — 반영하는 자리가 그 대상만 실패로 알린다. */
    @Test
    void aGoneTargetIsSkipped() {
        assertThat(check.unclearOf(OWNER, Change.ALL_DAY_OFF.draft(), List.of(UUID.randomUUID()), Map.of(), null))
                .isEmpty();
    }

    // ---------------------------------------------------------------- 돕는 것

    private Optional<ChangeUnclearReason> unclear(ScheduleDraft draft, Schedule series, OccurrenceScope said) {
        return unclear(draft, series, said, THIS);
    }

    private Optional<ChangeUnclearReason> unclear(
            ScheduleDraft draft, Schedule series, OccurrenceScope said, LocalDate pointed) {
        TargetSnapshot snapshot =
                new TargetSnapshot(series.startAt(), series.endAt(), series.allDay(), pointed, null, null, null);
        return check.unclearOf(OWNER, draft, List.of(series.id()), Map.of(series.id(), snapshot), said);
    }

    private Schedule series(ScheduleRecurrence recurrence, boolean allDay) {
        OffsetDateTime start = allDay
                ? OffsetDateTime.parse("2026-09-21T00:00+09:00")
                : OffsetDateTime.parse("2026-09-21T10:00+09:00");
        return schedules.given(Schedule.create(
                OWNER,
                new NewSchedule(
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
                        null)));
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
}

package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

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
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 3단계에 더한 변경 칸이 확정 일정에 어떻게 얹히는지 — 분 단위 이동의 셈, 새 제목, 옮겨 갈 종류, 종일 일정 거절.
 */
class ProposalScheduleMutatorChangeFieldsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-25T14:00+09:00");
    private static final OffsetDateTime END_AT = OffsetDateTime.parse("2026-09-25T15:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides occurrenceOverrides =
            new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new DeleteSchedule(schedules),
            null,
            null,
            occurrenceOverrides,
            new ReviseOccurrence(occurrenceOverrides),
            new CancelOccurrence(occurrenceOverrides),
            userId -> java.time.ZoneId.of("Asia/Seoul"),
            java.time.Clock.systemUTC(),
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor());

    @Test
    void shiftsByMinutesAndKeepsTheLength() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");

        mutator.update(proposal(draft(null, null, 30, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-25T14:30+09:00"));
        assertThat(schedules.lastSaved().endAt()).isEqualTo(OffsetDateTime.parse("2026-09-25T15:30+09:00"));
    }

    @Test
    void aNegativeShiftMovesItEarlierAcrossMidnight() {
        Schedule target = given(
                OffsetDateTime.parse("2026-09-25T00:10+09:00"),
                OffsetDateTime.parse("2026-09-25T00:40+09:00"),
                false,
                "Asia/Seoul");

        mutator.update(proposal(draft(null, null, -15, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-24T23:55+09:00"));
    }

    @Test
    void aMinuteShiftAddsOnTopOfADayShift() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");

        mutator.update(proposal(draft(null, 1, 30, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-26T14:30+09:00"));
    }

    /** 시각을 못 박은 쪽이 이긴다. 분 이동은 버려진다. */
    @Test
    void aClockTimeWinsOverAMinuteShift() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");

        mutator.update(proposal(draft(LocalTime.of(16, 0), null, 30, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-25T16:00+09:00"));
    }

    /**
     * 분 이동은 실제로 흐른 분이다. 뉴욕에서 서머타임이 끝나는 밤(2026-11-01) 01:30 EDT에서 한 시간 뒤는 벽시계로 다시
     * 01:30(EST)이다.
     */
    @Test
    void countsRealElapsedMinutesAcrossADaylightSavingChange() {
        Schedule target = given(
                OffsetDateTime.parse("2026-11-01T01:30-04:00"),
                OffsetDateTime.parse("2026-11-01T01:45-04:00"),
                false,
                "America/New_York");

        mutator.update(proposal(draft(null, null, 60, null, null)), target.id());

        assertThat(schedules.lastSaved().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-11-01T01:30-05:00").toInstant());
        assertThat(schedules.lastSaved().startAt().getOffset().getId()).isEqualTo("-05:00");
    }

    @Test
    void refusesAMinuteShiftOnAnAllDaySchedule() {
        Schedule target = given(
                OffsetDateTime.parse("2026-09-25T00:00+09:00"),
                OffsetDateTime.parse("2026-09-26T00:00+09:00"),
                true,
                "Asia/Seoul");

        assertThatThrownBy(() -> mutator.update(proposal(draft(null, null, 30, null, null)), target.id()))
                .isInstanceOf(AllDayTimeShiftException.class);
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void renamesAndMovesToTheMatchedCategory() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");
        UUID exercise = UUID.randomUUID();

        mutator.update(proposal(draft(null, null, null, "스케일링", exercise)), target.id());

        assertThat(schedules.lastSaved().title()).isEqualTo("스케일링");
        assertThat(schedules.lastSaved().categoryId()).isEqualTo(exercise);
        assertThat(schedules.lastSaved().startAt()).as("시각은 그대로").isEqualTo(START_AT);
    }

    @Test
    void theNameThatPointedAtTheEventIsNeverWrittenAsItsTitle() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");

        mutator.update(proposal(draft(null, null, 30, null, null)), target.id());

        assertThat(schedules.lastSaved().title()).isEqualTo("주간 팀 회의");
    }

    /** 새 주기를 말한 변경은 주기·요일·끝나는 날을 바꾼다. 시각과 이름은 그대로다. */
    @Test
    void turnsTheScheduleIntoARepeat() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");
        OffsetDateTime until = OffsetDateTime.parse("2026-10-31T23:59+09:00");

        mutator.update(proposal(repeat(DraftRecurrence.WEEKLY, List.of(1, 3, 5), until)), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
        assertThat(saved.recurrenceWeekdays()).containsExactly(1, 3, 5);
        assertThat(saved.recurrenceEndAt()).isEqualTo(until);
        assertThat(saved.startAt()).isEqualTo(START_AT);
        assertThat(saved.title()).isEqualTo("주간 팀 회의");
    }

    /** 끝나는 날을 말하지 않은 새 주기는 끝없이 돈다 — 새 반복이라 지금 끝나는 날을 남기지 않는다. */
    @Test
    void aRepeatWithoutAnEndRunsOn() {
        Schedule target = given(START_AT, END_AT, false, "Asia/Seoul");

        mutator.update(proposal(repeat(DraftRecurrence.DAILY, null, null)), target.id());

        assertThat(schedules.lastSaved().recurrence()).isEqualTo(ScheduleRecurrence.DAILY);
        assertThat(schedules.lastSaved().recurrenceEndAt()).isNull();
    }

    private static ScheduleDraft repeat(DraftRecurrence recurrence, List<Integer> weekdays, OffsetDateTime until) {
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
                until,
                null,
                null,
                null,
                null);
    }

    private static ScheduleDraft draft(
            LocalTime timeOfDay, Integer dayShift, Integer minuteShift, String newTitle, UUID categoryId) {
        return new ScheduleDraft(
                "회의",
                null,
                null,
                dayShift,
                timeOfDay,
                null,
                null,
                null,
                null,
                categoryId,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                minuteShift,
                newTitle,
                null);
    }

    private static ScheduleProposal proposal(ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "회의 30분 뒤로",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    private Schedule given(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay, String zone) {
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "주간 팀 회의",
                        null,
                        startAt,
                        endAt,
                        allDay,
                        zone,
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }
}

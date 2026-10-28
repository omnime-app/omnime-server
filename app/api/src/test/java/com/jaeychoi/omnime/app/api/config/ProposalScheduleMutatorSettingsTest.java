package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator.Occurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 변경이 함께 바꾸는 설정(알림·메모·색·시간대·카테고리 빼기·반복 끝 지우기·기념일)이 앱의 수정과 같은 길로 확정 일정에 얹히는지. 설정은 회차마다
 * 다를 수 없어 "이번 회차만"이어도 계열에 적는다.
 */
class ProposalScheduleMutatorSettingsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-11-03T14:30+09:00");
    private static final OffsetDateTime END_AT = OffsetDateTime.parse("2026-11-03T15:30+09:00");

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
            userId -> SEOUL,
            java.time.Clock.systemUTC(),
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor(),
            TeamScheduleChanges.none(),
            RecordScheduleEdit.none(),
            null,
            new ProposalSettingWriter(new ScheduleNotes(ownerId -> 20), null, null));

    @Test
    void replacesTheReminders() {
        Schedule target = given("치과", "2층", List.of(10), ScheduleRecurrence.NONE);

        mutator.update(proposal(settings(List.of(60, 1440), null, null, null)), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.reminderMinutesBeforeList()).containsExactlyInAnyOrder(60, 1440);
        assertThat(saved.startAt()).as("시각은 그대로").isEqualTo(START_AT);
        assertThat(saved.description()).as("메모는 그대로").isEqualTo("2층");
    }

    @Test
    void anEmptyListTurnsRemindersOff() {
        Schedule target = given("치과", null, List.of(10, 60), ScheduleRecurrence.NONE);

        mutator.update(proposal(settings(List.of(), null, null, null)), target.id());

        assertThat(schedules.lastSaved().reminderMinutesBeforeList()).isEmpty();
    }

    @Test
    void appendsToTheNotesThatAreThereWhenAccepted() {
        Schedule target = given("치과", "2층", List.of(), ScheduleRecurrence.NONE);

        mutator.update(proposal(settings(null, "보험증", null, "#E64545")), target.id());

        assertThat(schedules.lastSaved().description()).isEqualTo("2층\n보험증");
        assertThat(schedules.lastSaved().color()).isEqualTo("#E64545");
    }

    @Test
    void notesOverThePlanLimitAreRefusedLikeTheApp() {
        Schedule target = given("치과", "열 글자짜리 메모예요", List.of(), ScheduleRecurrence.NONE);

        assertThatThrownBy(() -> mutator.update(proposal(settings(null, "열 글자를 더 붙여요요", null, null)), target.id()))
                .isInstanceOf(PlanLimitExceededException.class);
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void takesItOutOfItsCategoryAndKeepsRepeatingWithoutAnEnd() {
        Schedule target = schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "헬스",
                        null,
                        START_AT,
                        END_AT,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        UUID.randomUUID(),
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        OffsetDateTime.parse("2026-12-24T23:59+09:00"))));
        DraftSettings clear =
                new DraftSettings(null, null, null, null, "America/New_York", true, true, null, null, null, null, null);

        mutator.update(proposal(draftWith(clear)), target.id());

        Schedule saved = schedules.lastSaved();
        assertThat(saved.categoryId()).isNull();
        assertThat(saved.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
        assertThat(saved.recurrenceEndAt()).isNull();
        assertThat(saved.timezone()).isEqualTo(ZoneId.of("America/New_York"));
    }

    @Test
    void setsTheYearAnAnniversaryStarted() {
        Schedule target = given("결혼기념일", null, List.of(), ScheduleRecurrence.YEARLY);
        DraftSettings year =
                new DraftSettings(null, null, null, null, null, false, false, 2019, null, null, null, null);

        mutator.update(proposal(draftWith(year)), target.id());

        assertThat(schedules.lastSaved().anniversarySinceYear()).isEqualTo(2019);
    }

    /** "이번 회차만 4시로, 알림은 1시간 전" — 시각은 그 회차에, 알림은 계열에. */
    @Test
    void settingsOnOneOccurrenceGoToTheWholeSeries() {
        Schedule target = given("주간 회의", null, List.of(10), ScheduleRecurrence.WEEKLY);
        LocalDate second = LocalDate.of(2026, 11, 10);
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                null,
                null,
                null,
                LocalTime.of(16, 0),
                null,
                null,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCourse.none(),
                new DraftSettings(List.of(60), null, null, null, null, false, false, null, null, null, null, null));

        mutator.update(proposal(draft), target.id(), new Occurrence(true, second));

        Schedule series = schedules.lastSaved();
        assertThat(series.reminderMinutesBeforeList()).containsExactly(60);
        assertThat(series.startAt()).as("계열의 시각은 그대로").isEqualTo(START_AT);
        assertThat(occurrenceOverrides.of(target.id()).on(second)).isPresent();
    }

    /** 설정만 온 "이번 회차만"도 계열에 적는다 — 종류만 온 변경과 달리 실패하지 않는다. */
    @Test
    void settingsAloneOnOneOccurrenceStillApply() {
        Schedule target = given("주간 회의", null, List.of(10), ScheduleRecurrence.WEEKLY);

        mutator.update(
                proposal(settings(List.of(30), null, null, null)),
                target.id(),
                new Occurrence(true, LocalDate.of(2026, 11, 10)));

        assertThat(schedules.lastSaved().reminderMinutesBeforeList()).containsExactly(30);
    }

    /** 모임 칸만 바꾸는 변경은 일정을 적지 않는다 — 그 칸을 모르는 조립에서는 반영하지 못한다고 알린다. */
    @Test
    void groupOnlySettingsDoNotTouchTheSchedule() {
        Schedule target = given("러닝", null, List.of(), ScheduleRecurrence.NONE);
        DraftSettings editing =
                new DraftSettings(null, null, null, null, null, false, false, null, null, null, true, null);

        assertThatThrownBy(() -> mutator.update(proposal(draftWith(editing)), target.id()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(schedules.saved()).isEmpty();
    }

    private static ScheduleDraft settings(List<Integer> reminders, String append, String replace, String color) {
        return draftWith(
                new DraftSettings(reminders, append, replace, color, null, false, false, null, null, null, null, null));
    }

    private static ScheduleDraft draftWith(DraftSettings settings) {
        return new ScheduleDraft(
                "치과",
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
                DraftRecurrence.NONE,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCourse.none(),
                settings);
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
                        "치과 알림 바꿔 줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    private Schedule given(String title, String notes, List<Integer> reminders, ScheduleRecurrence recurrence) {
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        title,
                        notes,
                        START_AT,
                        END_AT,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        reminders,
                        recurrence,
                        null)));
    }
}

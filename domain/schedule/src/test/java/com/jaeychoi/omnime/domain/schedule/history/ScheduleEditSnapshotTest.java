package com.jaeychoi.omnime.domain.schedule.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;

/** 무엇이 수정 기록의 한 칸이 되고 무엇이 되지 않는지. */
class ScheduleEditSnapshotTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-10-12T10:00:00+09:00");

    private final Schedule meeting = Schedule.create(OWNER, meeting());

    @Test
    void recordsTheTitleTimeAndLocationWithTheirBeforeAndAfterValues() {
        Schedule moved = meeting.applying(
                update("회의 4시로", null, START.plusHours(6), START.plusHours(7), null, "강남역", null, null, null));

        List<ScheduleEditChange> changes = snapshot(meeting).changesTo(snapshot(moved));

        assertThat(changes)
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.TITLE, ScheduleEditField.TIME, ScheduleEditField.LOCATION);
        assertThat(changes.get(0).before().title()).isEqualTo("주간 회의");
        assertThat(changes.get(0).after().title()).isEqualTo("회의 4시로");
        assertThat(changes.get(1).before().startAt()).isEqualTo(START);
        assertThat(changes.get(1).after().startAt()).isEqualTo(START.plusHours(6));
        assertThat(changes.get(1).after().allDay()).isFalse();
        assertThat(changes.get(1).after().timezone()).isEqualTo("Asia/Seoul");
        assertThat(changes.get(2).before()).isNull();
        assertThat(changes.get(2).after().location()).isEqualTo("강남역");
    }

    /** 메모는 바뀌었다는 것만 — 앞뒤 글을 기록에 남기지 않는다. */
    @Test
    void recordsOnlyThatTheNotesChangedAndNeverTheirText() {
        Schedule noted = meeting.applying(update(null, "비밀번호 1234", null, null, null, null, null, null, null));

        List<ScheduleEditChange> changes = snapshot(meeting).changesTo(snapshot(noted));

        assertThat(changes).containsExactly(new ScheduleEditChange(ScheduleEditField.NOTES, null, null));
    }

    @Test
    void recordsTheRecurrenceByTheSameNamesTheScheduleApiUses() {
        Schedule weekly = meeting.applying(
                update(null, null, null, null, null, null, ScheduleRecurrence.WEEKLY, List.of(1, 3), null));

        ScheduleEditChange change =
                snapshot(meeting).changesTo(snapshot(weekly)).get(0);

        assertThat(change.field()).isEqualTo(ScheduleEditField.RECURRENCE);
        assertThat(change.before().recurrence()).isEqualTo("NONE");
        assertThat(change.after().recurrence()).isEqualTo("WEEKLY");
        assertThat(change.after().recurrenceWeekdays()).containsExactly(1, 3);
    }

    /** 색·각자의 종류·알림은 기록이 아니다 — 같은 모습으로 본다. 같은 순간을 다른 오프셋으로 보내도 바뀐 것이 아니다. */
    @Test
    void ignoresColourCategoryRemindersAndTheSameInstantInAnotherOffset() {
        Schedule touched = meeting.applying(new ScheduleUpdate(
                null,
                null,
                START.withOffsetSameInstant(java.time.ZoneOffset.UTC),
                null,
                null,
                null,
                null,
                "#FF8A00",
                UUID.randomUUID(),
                false,
                List.of(10, 60),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false));

        assertThat(snapshot(meeting).changesTo(snapshot(touched))).isEmpty();
    }

    @Test
    void recordsTheCategoryTypeAndTheStepTitlesButNotTheirChecks() {
        ScheduleEditSnapshot before = ScheduleEditSnapshot.of(
                meeting, "PLAIN", List.of(step("자료 준비", null), step("회의실 예약", null)), List.of());
        ScheduleEditSnapshot checked = ScheduleEditSnapshot.of(
                meeting, "PLAIN", List.of(step("자료 준비", START), step("회의실 예약", null)), List.of());
        ScheduleEditSnapshot renamed = ScheduleEditSnapshot.of(
                meeting, "TODO", List.of(step("자료 만들기", null), step("회의실 예약", null)), List.of());

        assertThat(before.changesTo(checked)).isEmpty();
        List<ScheduleEditChange> changes = before.changesTo(renamed);
        assertThat(changes)
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.CATEGORY_TYPE, ScheduleEditField.STEPS);
        assertThat(changes.get(0).before().categoryType()).isEqualTo("PLAIN");
        assertThat(changes.get(0).after().categoryType()).isEqualTo("TODO");
        assertThat(changes.get(1).before().stepTitles()).containsExactly("자료 준비", "회의실 예약");
        assertThat(changes.get(1).after().stepTitles()).containsExactly("자료 만들기", "회의실 예약");
    }

    /** 코스는 바뀌었다는 것만 — 다시 저장해 id가 바뀐 줄은 바뀐 것이 아니다. */
    @Test
    void recordsThatTheCourseChangedWithoutCountingNewIds() {
        CourseStop cafe = stop("카페");
        CourseStop sameCafeAgain =
                new CourseStop(UUID.randomUUID(), cafe.day(), cafe.time(), cafe.title(), null, null, START.plusDays(1));
        ScheduleEditSnapshot before = ScheduleEditSnapshot.of(meeting, null, List.of(), List.of(cafe));

        assertThat(before.changesTo(ScheduleEditSnapshot.of(meeting, null, List.of(), List.of(sameCafeAgain))))
                .isEmpty();
        assertThat(before.changesTo(ScheduleEditSnapshot.of(meeting, null, List.of(), List.of(cafe, stop("해변")))))
                .containsExactly(new ScheduleEditChange(ScheduleEditField.COURSE, null, null));
    }

    private static ScheduleEditSnapshot snapshot(Schedule schedule) {
        return ScheduleEditSnapshot.of(schedule, null, List.of(), List.of());
    }

    private static ScheduleStep step(String title, OffsetDateTime doneAt) {
        return new ScheduleStep(UUID.randomUUID(), title, 0, doneAt);
    }

    private static CourseStop stop(String title) {
        return new CourseStop(UUID.randomUUID(), LocalDate.of(2026, 10, 12), LocalTime.NOON, title, null, null, START);
    }

    static ScheduleUpdate update(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String location,
            ScheduleRecurrence recurrence,
            List<Integer> weekdays,
            List<Integer> reminders) {
        return new ScheduleUpdate(
                title,
                description,
                startAt,
                endAt,
                allDay,
                null,
                location,
                null,
                null,
                false,
                reminders,
                recurrence,
                weekdays,
                null,
                null,
                null,
                false,
                null,
                false);
    }

    static NewSchedule meeting() {
        return new NewSchedule("주간 회의", null, START, START.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

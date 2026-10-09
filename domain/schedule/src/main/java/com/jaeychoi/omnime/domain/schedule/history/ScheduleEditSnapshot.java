package com.jaeychoi.omnime.domain.schedule.history;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;

/**
 * 수정 기록이 견주는 일정의 모습 — 함께 보는 값 가운데 기록하는 칸만. 고치기 전과 뒤를 떠서 {@link #changesTo}로 바뀐 칸을 낸다.
 *
 * <p>체크(완료·하위 작업)·각자의 알림·각자의 종류·색은 담지 않는다 — 그래서 그것만 바꾼 수정은 기록이 되지 않는다. 하위 작업은 제목 차례만,
 * 코스는 줄의 내용(날·시각·이름·장소·메모)만 본다 — 저장할 때마다 바뀌는 id와 체크는 바뀐 것이 아니다.
 *
 * @param categoryType 이 일정의 성격(모임 일정은 일정에 적힌 것, 개인 일정은 소유자 종류의 것). 없으면 비어 있다
 */
public record ScheduleEditSnapshot(
        Schedule schedule, String categoryType, List<String> stepTitles, List<CourseLine> course) {

    /** 코스 한 줄의 내용. id·적은 때는 빼고 견준다. */
    public record CourseLine(LocalDate day, LocalTime time, String title, String location, String memo) {
        static CourseLine of(CourseStop stop) {
            return new CourseLine(stop.day(), stop.time(), stop.title(), stop.location(), stop.memo());
        }
    }

    public ScheduleEditSnapshot {
        stepTitles = List.copyOf(stepTitles);
        course = List.copyOf(course);
    }

    public static ScheduleEditSnapshot of(
            Schedule schedule, String categoryType, List<ScheduleStep> steps, List<CourseStop> course) {
        return new ScheduleEditSnapshot(
                schedule,
                categoryType,
                steps.stream().map(ScheduleStep::title).toList(),
                course.stream().map(CourseLine::of).toList());
    }

    /** 이 모습에서 {@code after}로 가며 바뀐 칸. 차례는 앱이 그리는 차례(제목 → 시각 → … → 하위 작업)다. */
    public List<ScheduleEditChange> changesTo(ScheduleEditSnapshot after) {
        Schedule a = schedule;
        Schedule b = after.schedule;
        List<ScheduleEditChange> changes = new ArrayList<>();
        if (!Objects.equals(a.title(), b.title())) {
            changes.add(new ScheduleEditChange(
                    ScheduleEditField.TITLE, ScheduleEditValue.title(a.title()), ScheduleEditValue.title(b.title())));
        }
        if (!sameInstant(a.startAt(), b.startAt())
                || !sameInstant(a.endAt(), b.endAt())
                || a.allDay() != b.allDay()
                || !Objects.equals(a.timezone(), b.timezone())) {
            changes.add(new ScheduleEditChange(ScheduleEditField.TIME, timeOf(a), timeOf(b)));
        }
        if (!Objects.equals(a.location(), b.location())) {
            changes.add(new ScheduleEditChange(
                    ScheduleEditField.LOCATION,
                    ScheduleEditValue.location(a.location()),
                    ScheduleEditValue.location(b.location())));
        }
        if (!Objects.equals(a.description(), b.description())) {
            // 메모 글은 남기지 않는다 — 바뀌었다는 것만.
            changes.add(new ScheduleEditChange(ScheduleEditField.NOTES, null, null));
        }
        if (a.recurrence() != b.recurrence()
                || !Objects.equals(a.recurrenceWeekdays(), b.recurrenceWeekdays())
                || !sameInstant(a.recurrenceEndAt(), b.recurrenceEndAt())) {
            changes.add(new ScheduleEditChange(ScheduleEditField.RECURRENCE, recurrenceOf(a), recurrenceOf(b)));
        }
        if (!Objects.equals(categoryType, after.categoryType)) {
            changes.add(new ScheduleEditChange(
                    ScheduleEditField.CATEGORY_TYPE,
                    ScheduleEditValue.categoryType(categoryType),
                    ScheduleEditValue.categoryType(after.categoryType)));
        }
        if (!course.equals(after.course)) {
            changes.add(new ScheduleEditChange(ScheduleEditField.COURSE, null, null));
        }
        if (!stepTitles.equals(after.stepTitles)) {
            changes.add(new ScheduleEditChange(
                    ScheduleEditField.STEPS,
                    ScheduleEditValue.steps(stepTitles),
                    ScheduleEditValue.steps(after.stepTitles)));
        }
        return changes;
    }

    private static ScheduleEditValue timeOf(Schedule schedule) {
        return ScheduleEditValue.time(
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone() == null ? null : schedule.timezone().getId());
    }

    private static ScheduleEditValue recurrenceOf(Schedule schedule) {
        return ScheduleEditValue.recurrence(
                schedule.recurrence() == null ? null : schedule.recurrence().name(),
                schedule.recurrenceWeekdays(),
                schedule.recurrenceEndAt());
    }

    private static boolean sameInstant(OffsetDateTime a, OffsetDateTime b) {
        return a == null ? b == null : b != null && a.toInstant().equals(b.toInstant());
    }
}

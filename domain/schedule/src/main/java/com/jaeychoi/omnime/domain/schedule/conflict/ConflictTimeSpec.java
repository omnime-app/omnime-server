package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 겹침을 확인할 시간 — 아직 없는 일정(만들기 화면)·바뀐 시간(다시 묻기)·답할 일정이 모두 이것 하나로 묻는다. 칸은 일정의 시간 칸과 같다.
 *
 * @param timezone 하루 종일을 날로 셀 시간대. 일정의 {@code timezone}과 같은 뜻이다
 */
public record ConflictTimeSpec(
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        ScheduleRecurrence recurrence,
        List<Integer> recurrenceWeekdays,
        OffsetDateTime recurrenceEndAt,
        String timezone) {

    private static final String PROBE_TITLE = "conflict probe";

    public ConflictTimeSpec {
        recurrence = recurrence == null ? ScheduleRecurrence.NONE : recurrence;
        recurrenceWeekdays = recurrenceWeekdays == null ? List.of() : List.copyOf(recurrenceWeekdays);
    }

    /**
     * 펼칠 수 있는 일정 모양으로. 시각·시간대·반복 끝·요일 검사는 일정 저장과 같은 예외다(400). 저장소에 넣지 않는다.
     *
     * @throws InconsistentRecurrenceException 반복하지 않는데 반복 끝을, 매주가 아닌데 요일을 적었다
     */
    Schedule asSchedule(UUID userId) {
        if (recurrence == ScheduleRecurrence.NONE && recurrenceEndAt != null) {
            throw new InconsistentRecurrenceException("recurrenceEndAt needs a recurrence");
        }
        if (recurrence != ScheduleRecurrence.WEEKLY && !recurrenceWeekdays.isEmpty()) {
            throw new InconsistentRecurrenceException("recurrenceWeekdays need a WEEKLY recurrence");
        }
        return Schedule.create(
                userId,
                new NewSchedule(
                        PROBE_TITLE,
                        null,
                        startAt,
                        endAt,
                        allDay,
                        timezone,
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        recurrenceEndAt,
                        null,
                        recurrenceWeekdays));
    }
}

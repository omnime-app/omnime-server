package com.jaeychoi.omnime.domain.schedule.step;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceNotFoundException;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 단계 하나를 체크하거나 되돌린다.
 *
 * <p><b>단계를 다 해도 위를 저절로 완료하지 않는다.</b> 다섯 단계를 다 했어도 "보냈다"는 사람이
 * 판단한다. 저절로 닫으면 되돌리는 길을 또 만들어야 한다.
 *
 * <p><b>반복 일정은 회차마다 체크가 따로다</b>({@link ScheduleStepChecks}). 회차는 원래 날짜로 가리키고, 날짜 없이 온
 * 체크(옛 앱)는 "지금 회차" — 오늘을 포함해 그 뒤로 시작하는 첫 회차 — 에 적는다(결정 Q-C).
 */
@RequiredArgsConstructor
public class SetScheduleStepDone {

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final ScheduleStepChecks checks;
    private final ScheduleOccurrenceOverrides overrides;
    private final Clock clock;

    /** 날짜 없이 — 반복이면 일정 자신의 시간대에서 "지금 회차"다. */
    public void set(UUID userId, UUID scheduleId, UUID stepId, boolean done) {
        Schedule schedule = requireOwned(userId, scheduleId);
        set(schedule, stepId, done, null, schedule.timezone());
    }

    /**
     * @param occurrenceDate 반복 일정의 회차(원래 날짜). 비었으면 "지금 회차"다. 반복이 아니면 보지 않는다
     * @param zone 사용자 시간대 — 회차의 날을 센다
     */
    public void set(UUID userId, UUID scheduleId, UUID stepId, boolean done, LocalDate occurrenceDate, ZoneId zone) {
        set(requireOwned(userId, scheduleId), stepId, done, occurrenceDate, zone);
    }

    private void set(Schedule schedule, UUID stepId, boolean done, LocalDate occurrenceDate, ZoneId zone) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            if (steps.setDone(schedule.id(), stepId, done ? clock.instant() : null) == 0) {
                throw new ScheduleStepNotFoundException(stepId);
            }
            return;
        }
        if (steps.of(schedule.id()).stream().noneMatch(step -> step.id().equals(stepId))) {
            throw new ScheduleStepNotFoundException(stepId);
        }
        LocalDate date = occurrenceDate != null
                ? requireOccurrence(schedule, occurrenceDate, zone)
                : overrides.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
        if (done) {
            checks.check(schedule.id(), stepId, date, clock.instant());
        } else {
            checks.uncheck(schedule.id(), stepId, date);
        }
    }

    private static LocalDate requireOccurrence(Schedule schedule, LocalDate date, ZoneId zone) {
        if (!ScheduleOccurrences.of(schedule, zone).startsOn(date)) {
            throw new OccurrenceNotFoundException(schedule.id(), date);
        }
        return date;
    }

    private Schedule requireOwned(UUID userId, UUID scheduleId) {
        return schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId))
                .requireUserWritable();
    }
}

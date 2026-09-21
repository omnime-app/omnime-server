package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleStepNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 단계 하나를 체크하거나 되돌린다.
 *
 * <p><b>단계를 다 해도 위를 저절로 완료하지 않는다.</b> 다섯 단계를 다 했어도 "보냈다"는 사람이
 * 판단한다. 저절로 닫으면 되돌리는 길을 또 만들어야 한다.
 */
@RequiredArgsConstructor
public class SetScheduleStepDone {

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final Clock clock;

    public void set(UUID userId, UUID scheduleId, UUID stepId, boolean done) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        if (steps.setDone(scheduleId, stepId, done ? clock.instant() : null) == 0) {
            throw new ScheduleStepNotFoundException(stepId);
        }
    }
}

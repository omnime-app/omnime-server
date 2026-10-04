package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DeleteSchedule {

    private final ScheduleRepository schedules;

    /** 외부 캘린더가 원본을 가진 일정은 지우지 않는다. 지워도 다음 동기화가 되살린다. 지운 일정(지우기 전 모습)을 돌려준다. */
    public Schedule delete(UUID userId, UUID id) {
        Schedule current = schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
        if (current.isReadOnly()) {
            throw new ReadOnlyScheduleException(id);
        }
        schedules.deleteById(current.id());
        return current;
    }
}

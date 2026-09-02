package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetSchedule {

    private final ScheduleRepository schedules;

    public Schedule byIdForUser(UUID userId, UUID id) {
        return findForUser(userId, id).orElseThrow(() -> new ScheduleNotFoundException(id));
    }

    /**
     * 없을 수도 있는 조회. <b>없는 것이 정상인 자리가 있다</b> — 취소를 반영한 뒤 그 일정을 다시 읽으면
     * 없는 것이 맞고, 그때 예외를 던지면 성공한 요청이 실패로 보인다.
     */
    public Optional<Schedule> findForUser(UUID userId, UUID id) {
        return schedules.findByIdAndUserId(id, userId);
    }
}

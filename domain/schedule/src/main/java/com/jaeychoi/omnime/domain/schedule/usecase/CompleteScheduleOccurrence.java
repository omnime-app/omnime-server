package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 한 회차를 해냈다고 적는다.
 *
 * <p><b>읽기 전용 일정에도 적을 수 있다.</b> 완료는 우리 쪽 기록이지 원본 일정을 고치는 일이 아니다 —
 * 밖으로 내보내지 않으므로 가져온 캘린더는 이 값을 알지 못한다. 막으면 네이버에서 온 예약을 할 일로
 * 쓰는 사람이 체크만 못 하게 된다.
 *
 * <p>같은 회차를 두 번 눌러도 성공이다. 두 번째가 실패로 떨어지면 앱이 "문제가 생겼어요"를 띄우는데,
 * 실제로는 원하던 상태가 되어 있다.
 */
@RequiredArgsConstructor
public class CompleteScheduleOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleCompletions completions;
    private final Clock clock;

    public void complete(UUID userId, UUID scheduleId, LocalDate occurredOn) {
        requireOwned(userId, scheduleId);
        completions.complete(scheduleId, occurredOn, clock.instant());
    }

    private void requireOwned(UUID userId, UUID scheduleId) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
    }
}

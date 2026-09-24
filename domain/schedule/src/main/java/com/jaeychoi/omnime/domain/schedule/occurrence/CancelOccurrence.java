package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 반복 계열의 회차 하나를 지운다(DELETE /v1/schedules/{id}/occurrences/{date}). 옮김·이름은 버리고 지운 표시만 남긴다.
 * 두 번 불러도 같다.
 *
 * <p><b>완료 기록·하위 작업 체크는 두고 간다</b> — 원래대로 되돌리면 그대로 보이게. 남은 회차가 없어져도 막지 않는다.
 */
@RequiredArgsConstructor
public class CancelOccurrence {

    private final ScheduleOccurrenceOverrides overrides;

    /** 쓰기 전의 예외({@link ScheduleOccurrenceOverrides.Written#previous()})는 AI 취소의 되돌리기 사본이 된다. */
    public ScheduleOccurrenceOverrides.Written cancel(UUID userId, UUID scheduleId, LocalDate date, ZoneId zone) {
        return overrides
                .write(scheduleId, userId, date, (schedule, current) -> {
                    ScheduleOccurrences.of(schedule, zone, current).requireEditable(date);
                    current.requireRoomFor(scheduleId, date);
                    return Optional.of(OccurrenceOverride.cancelled(date));
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}

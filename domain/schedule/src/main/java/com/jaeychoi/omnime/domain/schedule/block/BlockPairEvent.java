package com.jaeychoi.omnime.domain.schedule.block;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 둘이 함께하기로 확정된 앞으로의 일정 하나. 반복 일정은 한 줄이다.
 *
 * @param nextStartAt 아직 시작하지 않은 첫 회차의 시작
 * @param remainingCount 앞으로 남은 회차 수 — 한 번뿐이면 1, 끝이 없는 반복이면 {@code null}. 끝이 있는 반복은 앞으로 400일 안의 회차까지
 *     센다
 * @param recurrence 반복 주기. 한 번뿐이면 {@code NONE}
 * @param recurrenceEndAt 반복이 끝나는 때. 끝이 없거나 한 번뿐이면 비어 있다
 * @param recurrenceWeekdays 매주 반복이 도는 요일(1=월 … 7=일). 비어 있으면 첫 회차의 요일이고, 매주가 아니면 늘 비어 있다
 * @param timezone 일정의 시간대 — 요일·날짜는 이것으로 읽는다
 * @param teamId 모임 일정이면 그 모임
 */
public record BlockPairEvent(
        UUID scheduleId,
        String title,
        Instant nextStartAt,
        boolean allDay,
        boolean recurring,
        Integer remainingCount,
        ScheduleRecurrence recurrence,
        Instant recurrenceEndAt,
        List<Integer> recurrenceWeekdays,
        ZoneId timezone,
        UUID teamId) {}

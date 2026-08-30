package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 월간 캘린더 그리드용 기간 조회. 커서 페이징({@link ListSchedules})과는 접근 패턴이 다르다 — 페이지 메타
 * 없이 기간과 겹치는 일정을 전부 반환한다.
 *
 * <p>겹침 조건은 {@code startAt < to AND COALESCE(endAt, startAt) > from}이다. 기간 안에 완전히
 * 들어가는 일정뿐 아니라 기간을 가로지르는 일정(기간 시작 전에 시작하거나 기간 후에 끝나는 경우)도
 * 포함한다. 경계에 딱 닿는 일정({@code endAt == from} 또는 {@code startAt == to})은 겹치지 않은 것으로
 * 본다.
 *
 * <p>반복 일정은 계열이 아직 끝나지 않았으면 첫 회차가 기간보다 앞서도 포함한다
 * ({@link ScheduleRepository#findOverlapping}). 회차로 펼치지 않고 계열 행을 그대로 내려보낸다.
 */
@RequiredArgsConstructor
public class ListSchedulesInRange {

    static final int MAX_RANGE_DAYS = 400;

    private final ScheduleRepository schedules;

    public List<Schedule> list(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        validate(from, to);
        return schedules.findOverlapping(userId, from, to);
    }

    private static void validate(OffsetDateTime from, OffsetDateTime to) {
        if (!to.isAfter(from)) {
            throw new InvalidScheduleRangeException();
        }
        if (to.isAfter(from.plusDays(MAX_RANGE_DAYS))) {
            throw new ScheduleRangeTooLargeException(MAX_RANGE_DAYS);
        }
    }
}

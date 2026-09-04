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
 * <p>겹침 조건은 {@code startAt < to AND (startAt >= from OR COALESCE(endAt, startAt) > from)}이다.
 * 기간 안에 완전히 들어가는 일정뿐 아니라 기간을 가로지르는 일정(기간 시작 전에 시작하거나 기간 후에
 * 끝나는 경우)도 포함한다. 기간은 {@code [from, to)}라 {@code startAt == to}인 일정은 다음 기간의
 * 것이고, 기간 전에 시작해 {@code endAt == from}에서 끝난 일정은 겹치지 않은 것으로 본다.
 *
 * <p><b>{@code startAt >= from}이 따로 붙어 있는 이유는 길이가 0인 일정 때문이다.</b> 끝을 적지 않은
 * 일정은 {@code COALESCE(endAt, startAt) == startAt}이라 끝이 {@code from}보다 뒤가 아니고, 종일 일정은
 * 그 날 00:00에서 시작한다. 겹침을 끝으로만 보면 "그 날 하루"를 정확히 요청했을 때
 * {@code startAt == from}이 되어 그 날의 종일 일정이 전부 빠진다.
 *
 * <p><b>하루의 경계를 서버가 정하지 않는다.</b> {@code from}/{@code to}는 오프셋이 붙은 시각으로
 * 들어오고, 그것을 자른 것은 사용자의 달력을 그리는 클라이언트다. {@code users.timezone}으로 다시
 * 자르지 않는 이유는 지금 보고 있는 달력의 시간대와 프로필의 시간대가 같다는 보장이 없어서다 —
 * 여행 중에는 다르다. 판정은 전부 순간으로 이루어지므로 어느 시간대의 자정으로 잘라도 규칙이 같다.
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

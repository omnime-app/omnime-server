package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.model.CursorPage;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 검색 화면용 커서 페이징. {@link ListSchedules}와 페이징 방식은 같고 거르는 조건과 정렬만 다르다.
 *
 * <p>정렬은 {@code period}가 정한다. {@link SchedulePeriod#UPCOMING}은 {@code startAt ASC, id ASC}로
 * 가까운 일정부터, 나머지는 {@code startAt DESC, id DESC}로 최근 일정부터 읽는다. 과거를 포함하는
 * 검색을 오름차순으로 주면 계정에서 가장 오래된 일정이 첫 화면을 차지한다 — 찾는 것은 대개 최근
 * 것이다.
 *
 * <p>"아직 끝나지 않았는지"의 기준 시각(anchor)은 첫 페이지에서 정해 커서에 싣는다. 페이지를 넘기는
 * 사이 시간이 흘러도 같은 기준으로 걸러야 항목이 뒤늦게 끼어들거나 사라지지 않는다.
 */
@RequiredArgsConstructor
public class SearchSchedules {

    private final ScheduleRepository schedules;
    private final Clock clock;

    public CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, String cursor, int limit) {
        if (limit < 1 || limit > ListSchedules.MAX_LIMIT) {
            throw new InvalidScheduleLimitException(limit);
        }

        if (cursor != null && !cursor.isBlank()) {
            return schedules.searchAfterCursor(userId, criteria, ScheduleCursor.decode(cursor), limit);
        }
        OffsetDateTime anchor = clock.instant().atOffset(ZoneOffset.UTC);
        return schedules.search(userId, criteria, anchor, limit);
    }
}

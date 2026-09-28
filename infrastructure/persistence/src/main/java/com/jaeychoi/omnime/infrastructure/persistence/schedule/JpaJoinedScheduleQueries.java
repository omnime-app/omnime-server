package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 함께하는 일정의 목록 읽기. 쿼리와 풀기·거르기는 {@link JpaScheduleRepository}의 것을 그대로 쓴다 — 소유 쿼리와 같은 자리에 있어야
 * 조건이 어긋나지 않는다. 이 클래스는 포트만 낸다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaJoinedScheduleQueries implements JoinedScheduleQueries {

    private final JpaScheduleRepository schedules;

    @Override
    public List<Schedule> findAllByIdIn(Collection<UUID> ids) {
        return schedules.findAllByIdIn(ids);
    }

    @Override
    public List<Schedule> findOverlapping(Collection<UUID> ids, OffsetDateTime from, OffsetDateTime to) {
        return schedules.findOverlapping(ids, from, to);
    }

    @Override
    public List<Schedule> findCountingDaysStartedBefore(Collection<UUID> ids, OffsetDateTime to) {
        return schedules.findCountingDaysStartedBefore(ids, to);
    }

    @Override
    public List<Schedule> findOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        return schedules.findOverdue(ids, since, asOf, limit);
    }

    @Override
    public long countOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf) {
        return schedules.countOverdue(ids, since, asOf);
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(Collection<UUID> ids, OffsetDateTime anchor, int limit) {
        return schedules.findFromAnchor(ids, anchor, limit);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(Collection<UUID> ids, ScheduleCursor cursor, int limit) {
        return schedules.findAfterCursor(ids, cursor, limit);
    }

    @Override
    public CursorPage<Schedule> search(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            int limit) {
        return schedules.search(ids, hidden, criteria, anchor, limit);
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            ScheduleCursor cursor,
            int limit) {
        return schedules.searchAfterCursor(ids, hidden, criteria, cursor, limit);
    }
}

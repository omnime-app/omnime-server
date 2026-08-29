package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 테스트 전용 인메모리 구현.
 *
 * <p>실제 어댑터({@code infrastructure:persistence})가 SQL로 지켜야 할 계약 — 소유자 일치, {@code
 * startAt ASC, id ASC} 정렬, 커서 튜플 비교, {@code limit+1}로 다음 페이지 존재 여부 판단, {@code
 * COALESCE(endAt, startAt)}로 진행/겹침 판정, 반복 계열의 기간 포함 판정 — 을 그대로 흉내낸다.
 */
final class InMemoryScheduleRepository implements ScheduleRepository {

    private final Map<UUID, Schedule> stored = new ConcurrentHashMap<>();

    @Override
    public Schedule save(Schedule schedule) {
        stored.put(schedule.id(), schedule);
        return schedule;
    }

    @Override
    public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(schedule -> schedule.userId().equals(userId));
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
        List<Schedule> sorted = sortedForUser(userId).stream()
                .filter(schedule -> notEndedBefore(schedule, anchor))
                .toList();
        return slice(sorted, limit, anchor);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        List<Schedule> sorted = sortedForUser(userId).stream()
                .filter(schedule -> notEndedBefore(schedule, cursor.anchor()))
                .filter(schedule -> isAfterCursor(schedule, cursor))
                .toList();
        return slice(sorted, limit, cursor.anchor());
    }

    @Override
    public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        return sortedForUser(userId).stream()
                .filter(schedule -> overlaps(schedule, from, to) || seriesReachesInto(schedule, from, to))
                .toList();
    }

    @Override
    public void deleteById(UUID id) {
        stored.remove(id);
    }

    private List<Schedule> sortedForUser(UUID userId) {
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .sorted(Comparator.comparing(Schedule::startAt).thenComparing(Schedule::id))
                .toList();
    }

    /** {@code COALESCE(endAt, startAt) > anchor} — 아직 끝나지 않은(진행 중이거나 미래) 일정이다. */
    private static boolean notEndedBefore(Schedule schedule, OffsetDateTime anchor) {
        return effectiveEnd(schedule).isAfter(anchor);
    }

    /** {@code startAt < to AND COALESCE(endAt, startAt) > from} — 기간과 겹치는 일정이다. */
    private static boolean overlaps(Schedule schedule, OffsetDateTime from, OffsetDateTime to) {
        return schedule.startAt().isBefore(to) && effectiveEnd(schedule).isAfter(from);
    }

    /**
     * {@code recurrence <> NONE AND startAt <= to AND (recurrenceEndAt IS NULL OR recurrenceEndAt >=
     * from)} — 아직 끝나지 않은 반복 계열이다.
     */
    private static boolean seriesReachesInto(Schedule schedule, OffsetDateTime from, OffsetDateTime to) {
        return schedule.recurrence() != ScheduleRecurrence.NONE
                && !schedule.startAt().isAfter(to)
                && (schedule.recurrenceEndAt() == null
                        || !schedule.recurrenceEndAt().isBefore(from));
    }

    private static OffsetDateTime effectiveEnd(Schedule schedule) {
        return schedule.endAt() != null ? schedule.endAt() : schedule.startAt();
    }

    private static boolean isAfterCursor(Schedule schedule, ScheduleCursor cursor) {
        int comparison = schedule.startAt().compareTo(cursor.startAt());
        if (comparison != 0) {
            return comparison > 0;
        }
        return schedule.id().compareTo(cursor.id()) > 0;
    }

    private static CursorPage<Schedule> slice(List<Schedule> sorted, int limit, OffsetDateTime anchor) {
        boolean hasNext = sorted.size() > limit;
        List<Schedule> content = new ArrayList<>(hasNext ? sorted.subList(0, limit) : sorted);
        String nextCursor = hasNext
                ? new ScheduleCursor(
                                anchor,
                                content.get(content.size() - 1).startAt(),
                                content.get(content.size() - 1).id())
                        .encode()
                : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }
}

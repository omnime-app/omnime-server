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
 * startAt ASC, id ASC} 정렬, 커서 튜플 비교, {@code limit+1}로 다음 페이지 존재 여부 판단 — 을 그대로
 * 흉내낸다.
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
    public CursorPage<Schedule> findFromStart(UUID userId, OffsetDateTime from, int limit) {
        List<Schedule> sorted = sortedForUser(userId).stream()
                .filter(schedule -> !schedule.startAt().isBefore(from))
                .toList();
        return slice(sorted, limit);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        List<Schedule> sorted = sortedForUser(userId).stream()
                .filter(schedule -> isAfterCursor(schedule, cursor))
                .toList();
        return slice(sorted, limit);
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

    private static boolean isAfterCursor(Schedule schedule, ScheduleCursor cursor) {
        int comparison = schedule.startAt().compareTo(cursor.startAt());
        if (comparison != 0) {
            return comparison > 0;
        }
        return schedule.id().compareTo(cursor.id()) > 0;
    }

    private static CursorPage<Schedule> slice(List<Schedule> sorted, int limit) {
        boolean hasNext = sorted.size() > limit;
        List<Schedule> content = new ArrayList<>(hasNext ? sorted.subList(0, limit) : sorted);
        String nextCursor = hasNext
                ? new ScheduleCursor(
                                content.get(content.size() - 1).startAt(),
                                content.get(content.size() - 1).id())
                        .encode()
                : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }
}

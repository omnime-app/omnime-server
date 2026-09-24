package com.jaeychoi.omnime.domain.schedule.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 테스트 전용 인메모리 구현. {@code (scheduleId, occurredOn)}이 한 벌인 것을 집합으로 흉내낸다. */
public final class InMemoryScheduleCompletions implements ScheduleCompletions {

    private final Map<UUID, Set<LocalDate>> stored = new ConcurrentHashMap<>();

    @Override
    public void complete(UUID scheduleId, LocalDate occurredOn, Instant completedAt) {
        stored.computeIfAbsent(scheduleId, id -> ConcurrentHashMap.newKeySet()).add(occurredOn);
    }

    @Override
    public void uncomplete(UUID scheduleId, LocalDate occurredOn) {
        Set<LocalDate> dates = stored.get(scheduleId);
        if (dates != null) {
            dates.remove(occurredOn);
        }
    }

    @Override
    public Map<UUID, List<LocalDate>> datesIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        return scheduleIds.stream()
                .filter(stored::containsKey)
                .collect(Collectors.toMap(id -> id, id -> between(id, from, to)))
                .entrySet()
                .stream()
                .filter(entry -> !entry.getValue().isEmpty())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public List<LocalDate> datesSince(UUID scheduleId, LocalDate from) {
        return between(scheduleId, from, LocalDate.MAX);
    }

    @Override
    public long countFor(UUID scheduleId) {
        return stored.getOrDefault(scheduleId, Set.of()).size();
    }

    @Override
    public Set<UUID> completedAmong(Collection<UUID> scheduleIds) {
        return scheduleIds.stream()
                .filter(scheduleId -> !stored.getOrDefault(scheduleId, Set.of()).isEmpty())
                .collect(Collectors.toSet());
    }

    /** 날짜가 {@code fromDate}이거나 뒤인 기록을 다른 일정으로 옮긴다. 계열 쪼개기의 대역이 쓴다. */
    public void moveFrom(UUID from, LocalDate fromDate, UUID to) {
        Set<LocalDate> dates = stored.getOrDefault(from, Set.of());
        List<LocalDate> moving =
                dates.stream().filter(date -> !date.isBefore(fromDate)).toList();
        moving.forEach(date -> {
            dates.remove(date);
            stored.computeIfAbsent(to, id -> ConcurrentHashMap.newKeySet()).add(date);
        });
    }

    private List<LocalDate> between(UUID scheduleId, LocalDate from, LocalDate to) {
        return stored.getOrDefault(scheduleId, Set.of()).stream()
                .filter(date -> !date.isBefore(from) && !date.isAfter(to))
                .sorted(Comparator.naturalOrder())
                .toList();
    }
}

package com.jaeychoi.omnime.domain.schedule.step;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 하위 작업 회차 체크의 메모리 대역. 키는 (단계, 회차 날짜)다. */
public final class InMemoryScheduleStepChecks implements ScheduleStepChecks {

    private record Key(UUID scheduleId, UUID stepId, LocalDate date) {}

    private final Map<Key, OffsetDateTime> stored = new LinkedHashMap<>();

    @Override
    public Map<UUID, OffsetDateTime> on(UUID scheduleId, LocalDate occurrenceDate) {
        Map<UUID, OffsetDateTime> found = new HashMap<>();
        stored.forEach((key, doneAt) -> {
            if (key.scheduleId().equals(scheduleId) && key.date().equals(occurrenceDate)) {
                found.put(key.stepId(), doneAt);
            }
        });
        return found;
    }

    @Override
    public Map<UUID, Map<LocalDate, Integer>> counts(Map<UUID, Set<LocalDate>> occurrences) {
        Map<UUID, Map<LocalDate, Integer>> counts = new HashMap<>();
        stored.keySet().forEach(key -> {
            if (occurrences.getOrDefault(key.scheduleId(), Set.of()).contains(key.date())) {
                counts.computeIfAbsent(key.scheduleId(), id -> new HashMap<>()).merge(key.date(), 1, Integer::sum);
            }
        });
        return counts;
    }

    @Override
    public void check(UUID scheduleId, UUID stepId, LocalDate occurrenceDate, Instant at) {
        stored.putIfAbsent(new Key(scheduleId, stepId, occurrenceDate), at.atOffset(ZoneOffset.UTC));
    }

    @Override
    public void uncheck(UUID scheduleId, UUID stepId, LocalDate occurrenceDate) {
        stored.remove(new Key(scheduleId, stepId, occurrenceDate));
    }

    @Override
    public java.util.List<Check> allOf(UUID scheduleId) {
        return stored.entrySet().stream()
                .filter(entry -> entry.getKey().scheduleId().equals(scheduleId))
                .map(entry -> new Check(entry.getKey().stepId(), entry.getKey().date(), entry.getValue()))
                .toList();
    }

    /** 그 계열의 체크 전부 수. */
    public int countFor(UUID scheduleId) {
        return (int) stored.keySet().stream()
                .filter(key -> key.scheduleId().equals(scheduleId))
                .count();
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class JpaScheduleCompletions implements ScheduleCompletions {

    private final ScheduleCompletionJpaRepository completions;

    @Override
    public void complete(UUID scheduleId, LocalDate occurredOn, Instant completedAt) {
        completions.upsert(scheduleId, occurredOn, completedAt);
    }

    @Override
    public void uncomplete(UUID scheduleId, LocalDate occurredOn) {
        completions.deleteRow(scheduleId, occurredOn);
    }

    @Override
    public Map<UUID, List<LocalDate>> datesIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        return completions.findInRange(scheduleIds, from, to).stream()
                .collect(Collectors.groupingBy(
                        row -> (UUID) row[0], Collectors.mapping(row -> (LocalDate) row[1], Collectors.toList())));
    }

    @Override
    public List<LocalDate> datesSince(UUID scheduleId, LocalDate from) {
        return completions.findSince(scheduleId, from);
    }

    @Override
    public long countFor(UUID scheduleId) {
        return completions.countByScheduleId(scheduleId);
    }

    @Override
    public Set<UUID> completedAmong(Collection<UUID> scheduleIds) {
        return scheduleIds.isEmpty() ? Set.of() : Set.copyOf(completions.findCompletedAmong(scheduleIds));
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;

import lombok.RequiredArgsConstructor;

/**
 * 반복 일정의 하위 작업 회차 체크. 계열 저장소가 계열을 저장하는 트랜잭션 안에서 이것을 불러 반복을 켜고 끌 때 체크를 옮겨
 * 담는다({@link #follow}).
 */
@RequiredArgsConstructor
final class JpaScheduleStepChecks implements ScheduleStepChecks {

    private final ScheduleStepCheckJpaRepository checks;
    private final ScheduleStepJpaRepository steps;
    private final ScheduleJpaRepository schedules;

    @Override
    public Map<UUID, OffsetDateTime> on(UUID scheduleId, LocalDate occurrenceDate) {
        return checks.findAllByScheduleIdAndOccurrenceDate(scheduleId, occurrenceDate).stream()
                .collect(Collectors.toMap(ScheduleStepCheckEntity::stepId, ScheduleStepCheckEntity::doneAt));
    }

    @Override
    public Map<UUID, Map<LocalDate, Integer>> counts(Map<UUID, Set<LocalDate>> occurrences) {
        Set<LocalDate> dates = new HashSet<>();
        occurrences.values().forEach(dates::addAll);
        if (occurrences.isEmpty() || dates.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<LocalDate, Integer>> counts = new HashMap<>();
        for (ScheduleStepCheckEntity check : checks.findAmong(occurrences.keySet(), dates)) {
            if (occurrences.getOrDefault(check.scheduleId(), Set.of()).contains(check.occurrenceDate())) {
                counts.computeIfAbsent(check.scheduleId(), id -> new HashMap<>())
                        .merge(check.occurrenceDate(), 1, Integer::sum);
            }
        }
        return counts;
    }

    @Override
    public void check(UUID scheduleId, UUID stepId, LocalDate occurrenceDate, Instant at) {
        checks.upsert(scheduleId, stepId, occurrenceDate, at);
    }

    @Override
    public void uncheck(UUID scheduleId, UUID stepId, LocalDate occurrenceDate) {
        checks.deleteRow(scheduleId, stepId, occurrenceDate);
    }

    @Override
    public java.util.List<Check> allOf(UUID scheduleId) {
        return checks.findAllByScheduleId(scheduleId).stream()
                .map(check -> new Check(check.stepId(), check.occurrenceDate(), check.doneAt()))
                .toList();
    }

    /**
     * 반복을 켜고 끌 때 체크를 옮겨 담는다(설계 3-7). 날은 사용자 프로필 시간대로 센다.
     *
     * <ul>
     *   <li>반복을 켬: 체크된 단계의 해낸 때를 첫 회차의 체크로 옮기고 계열 칸을 비운다.
     *   <li>반복을 끔: 새 첫날 회차의 체크가 있으면 계열 칸으로 옮기고, 회차 체크는 모두 지운다.
     * </ul>
     */
    void follow(UUID userId, Schedule before, Schedule after) {
        boolean wasRecurring = before.recurrence() != ScheduleRecurrence.NONE;
        boolean isRecurring = after.recurrence() != ScheduleRecurrence.NONE;
        if (wasRecurring == isRecurring) {
            return;
        }
        ZoneId zone = zoneOf(userId, after);
        if (isRecurring) {
            LocalDate first = ScheduleOccurrences.of(after, zone)
                    .firstKey()
                    .orElse(after.startAt().atZoneSameInstant(zone).toLocalDate());
            for (ScheduleStepEntity step : steps.findAllByScheduleIdOrderBySortOrderAsc(after.id())) {
                OffsetDateTime doneAt = step.toDomain().doneAt();
                if (doneAt != null) {
                    checks.upsert(after.id(), step.toDomain().id(), first, doneAt.toInstant());
                    steps.setDone(after.id(), step.toDomain().id(), null);
                }
            }
            return;
        }
        LocalDate firstDay = after.startAt().atZoneSameInstant(zone).toLocalDate();
        Map<UUID, OffsetDateTime> onFirstDay = on(after.id(), firstDay);
        onFirstDay.forEach(
                (stepId, doneAt) -> steps.setDone(after.id(), stepId, doneAt.withOffsetSameInstant(ZoneOffset.UTC)));
        checks.deleteAllOf(after.id());
    }

    private ZoneId zoneOf(UUID userId, Schedule schedule) {
        return schedules
                .findUserTimezone(userId)
                .flatMap(JpaScheduleStepChecks::parseZone)
                .orElse(schedule.timezone());
    }

    private static Optional<ZoneId> parseZone(String zone) {
        try {
            return Optional.of(ZoneId.of(zone));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }
}

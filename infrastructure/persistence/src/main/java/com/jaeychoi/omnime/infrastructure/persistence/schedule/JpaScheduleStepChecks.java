package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
 * 반복 일정의 하위 작업 회차 체크. 계열 저장소가 계열을 저장하는 트랜잭션 안에서 이것을 불러 반복을 켜고 끌 때(반복 없는 일정은 시작 날이
 * 바뀔 때) 체크의 날을 옮긴다({@link #follow}).
 */
@RequiredArgsConstructor
final class JpaScheduleStepChecks implements ScheduleStepChecks {

    private final ScheduleStepCheckJpaRepository checks;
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
     * 계열이 저장될 때 체크의 날을 맞춘다(설계 3-7, 재설계 PR-E 3-2 — 체크는 한 곳). 회차 키는 사용자 프로필 시간대로, 반복 없는 일정의 날은 일정
     * 시간대의 시작 날로 센다.
     *
     * <ul>
     *   <li>반복 없음 → 없음: 시작 날이 바뀌었으면 체크를 새 시작 날로 옮긴다.
     *   <li>반복을 켬: 시작 날의 체크를 첫 회차의 체크로 옮긴다.
     *   <li>반복을 끔: 새 첫날 회차의 체크만 남겨 시작 날로 옮기고, 나머지 회차 체크는 지운다.
     * </ul>
     */
    void follow(UUID userId, Schedule before, Schedule after) {
        boolean wasRecurring = before.recurrence() != ScheduleRecurrence.NONE;
        boolean isRecurring = after.recurrence() != ScheduleRecurrence.NONE;
        if (!wasRecurring && !isRecurring) {
            LocalDate from = startDay(before);
            LocalDate to = startDay(after);
            if (!from.equals(to)) {
                checks.moveAllTo(after.id(), to);
            }
            return;
        }
        if (wasRecurring == isRecurring) {
            return;
        }
        ZoneId zone = zoneOf(userId, after);
        if (isRecurring) {
            LocalDate first = ScheduleOccurrences.of(after, zone)
                    .firstKey()
                    .orElse(after.startAt().atZoneSameInstant(zone).toLocalDate());
            checks.moveAllTo(after.id(), first);
            return;
        }
        LocalDate firstDay = after.startAt().atZoneSameInstant(zone).toLocalDate();
        checks.deleteAllExceptOn(after.id(), firstDay);
        checks.moveAllTo(after.id(), startDay(after));
    }

    /** 반복 없는 일정의 체크가 사는 날 — 시작 시각을 일정 시간대로 읽은 날(옮기기의 {@code (start_at AT TIME ZONE timezone)::date}와 같다). */
    static LocalDate startDay(Schedule schedule) {
        return schedule.startAt().atZoneSameInstant(schedule.timezone()).toLocalDate();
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

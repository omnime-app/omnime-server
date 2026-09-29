package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetTimesLookup;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 대상 일정들의 지금 시각을 한 번에 읽는다. 편집자로 함께하는 일정도 읽는다 — 읽지 못하면 그 사이 바뀌었는지 모른 채 넣게 된다.
 * 고칠 수 없는 남의 일정과 지워진 일정은 조회에서 빠진다.
 */
@RequiredArgsConstructor
final class ScheduleTargetTimesLookup implements TargetTimesLookup {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final UserTimezoneResolver timezones;
    private final SharedTargetSchedules shared;

    @Override
    public Map<UUID, TargetSnapshot> timesOf(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        return visible(userId, scheduleIds).stream()
                .collect(Collectors.toMap(
                        Schedule::id,
                        schedule -> new TargetSnapshot(schedule.startAt(), schedule.endAt(), schedule.allDay())));
    }

    /**
     * 그 회차의 지금 모습 — 회차 예외를 따른다. 지운 회차·더는 회차가 아닌 날짜는 빈 값이다. 날은 사용자 시간대로 센다(찾을 때
     * 고정한 날짜와 같은 자).
     */
    @Override
    public Map<UUID, Optional<TargetSnapshot>> occurrenceTimesOf(UUID userId, Map<UUID, LocalDate> occurrences) {
        if (occurrences.isEmpty()) {
            return Map.of();
        }
        List<Schedule> found = visible(userId, occurrences.keySet());
        Map<UUID, OccurrenceOverrides> overrides =
                occurrenceOverrides.of(found.stream().map(Schedule::id).toList());
        ZoneId zone = timezones.timezoneOf(userId);
        Map<UUID, Optional<TargetSnapshot>> now = new HashMap<>();
        for (Schedule schedule : found) {
            now.put(
                    schedule.id(),
                    ScheduleOccurrences.of(
                                    schedule, zone, overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none()))
                            .occurrenceOn(occurrences.get(schedule.id()))
                            .map(occurrence ->
                                    new TargetSnapshot(occurrence.startAt(), occurrence.endAt(), occurrence.allDay())));
        }
        return now;
    }

    private List<Schedule> visible(UUID userId, Collection<UUID> scheduleIds) {
        List<Schedule> found = new java.util.ArrayList<>(schedules.findAllByIdInAndUserId(scheduleIds, userId));
        java.util.Set<UUID> owned = found.stream().map(Schedule::id).collect(Collectors.toSet());
        shared.editableBy(userId).stream()
                .map(SharedTargetSchedules.SharedTarget::seen)
                .filter(schedule -> scheduleIds.contains(schedule.id()) && !owned.contains(schedule.id()))
                .forEach(found::add);
        return found;
    }
}

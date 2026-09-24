package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetTimesLookup;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/** 대상 일정들의 지금 시각을 한 번에 읽는다. 남의 일정과 지워진 일정은 조회에서 빠진다. */
@RequiredArgsConstructor
final class ScheduleTargetTimesLookup implements TargetTimesLookup {

    private final ScheduleRepository schedules;

    @Override
    public Map<UUID, TargetSnapshot> timesOf(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        return schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(
                        Schedule::id,
                        schedule -> new TargetSnapshot(schedule.startAt(), schedule.endAt(), schedule.allDay())));
    }
}

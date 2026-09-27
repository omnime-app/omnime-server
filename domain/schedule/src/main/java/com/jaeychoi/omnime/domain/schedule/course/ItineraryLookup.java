package com.jaeychoi.omnime.domain.schedule.course;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/** 코스를 고치는 세 길이 함께 쓰는 앞문 — 그 사람의 일정인지, 여정인지 본다. */
@RequiredArgsConstructor
final class ItineraryLookup {

    private final ScheduleRepository schedules;
    private final ItineraryCategories itineraries;

    ItineraryDays daysOf(UUID ownerId, UUID scheduleId) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, ownerId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (schedule.categoryId() == null || !itineraries.idsFor(ownerId).contains(schedule.categoryId())) {
            throw new NotItineraryScheduleException(scheduleId);
        }
        return ItineraryDays.of(schedule);
    }
}

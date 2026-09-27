package com.jaeychoi.omnime.domain.schedule.course;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/** 한 줄을 지운다. 되돌리기는 앱이 같은 값으로 다시 더한다 — 서버가 지운 줄을 들고 있지 않는다. */
public class DeleteCourseStop {

    private final ItineraryLookup itinerary;
    private final CourseStops courseStops;

    public DeleteCourseStop(ScheduleRepository schedules, ItineraryCategories itineraries, CourseStops courseStops) {
        this.itinerary = new ItineraryLookup(schedules, itineraries);
        this.courseStops = courseStops;
    }

    public void delete(UUID ownerId, UUID scheduleId, UUID stopId) {
        itinerary.daysOf(ownerId, scheduleId);
        if (courseStops.delete(scheduleId, stopId) == 0) {
            throw new CourseStopNotFoundException(stopId);
        }
    }
}

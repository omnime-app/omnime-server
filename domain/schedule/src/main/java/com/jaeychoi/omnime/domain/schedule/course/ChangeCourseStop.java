package com.jaeychoi.omnime.domain.schedule.course;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * 한 줄을 통째로 바꾼다 — 시각만 바꾸는 휠도, 편집 시트도 이 길이다. 시각을 지우는 것(시간 미정)과 "안 보냄"을 가를 수
 * 있도록 부분 수정이 아니라 통째다.
 *
 * <p><b>날을 바꿀 때만</b> 기간을 본다. 여정을 줄여 기간 밖에 남은 줄도 메모·시각은 고칠 수 있어야 한다 — 막으면 그 줄은
 * 지우는 것 말고 할 수 있는 일이 없다.
 */
public class ChangeCourseStop {

    private final ItineraryLookup itinerary;
    private final CourseStops courseStops;
    private final CourseStopLimits limits;

    public ChangeCourseStop(
            ScheduleRepository schedules,
            ItineraryCategories itineraries,
            CourseStops courseStops,
            CourseStopLimits limits) {
        this.itinerary = new ItineraryLookup(schedules, itineraries);
        this.courseStops = courseStops;
        this.limits = limits;
    }

    public List<CourseStop> change(UUID ownerId, UUID scheduleId, UUID stopId, CourseStopDraft draft) {
        ItineraryDays days = itinerary.daysOf(ownerId, scheduleId);
        CourseStop previous = courseStops.of(scheduleId).stream()
                .filter(stop -> stop.id().equals(stopId))
                .findFirst()
                .orElseThrow(() -> new CourseStopNotFoundException(stopId));
        if (!previous.day().equals(draft.day())) {
            AddCourseStops.requireWithin(days, draft);
        }
        CourseTextRules.check(limits, draft, previous);

        if (courseStops.replace(scheduleId, previous.changedTo(draft)) == 0) {
            throw new CourseStopNotFoundException(stopId);
        }
        return courseStops.of(scheduleId);
    }
}

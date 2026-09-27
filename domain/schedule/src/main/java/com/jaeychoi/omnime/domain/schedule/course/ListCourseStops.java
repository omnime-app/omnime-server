package com.jaeychoi.omnime.domain.schedule.course;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 코스를 읽는다. <b>보일지는 부르는 쪽이 정한다</b> — 여정에서 다른 성격으로 바꾼 일정은 표에 코스가 남아 있어도 싣지 않는다
 * (다시 여정으로 바꾸면 그대로 보인다). 공유받은 사람에게는 소유자 종류의 성격이 기준이라 목록마다 판단이 달라 여기서 가르지 않는다.
 */
@RequiredArgsConstructor
public class ListCourseStops {

    private final CourseStops courseStops;

    public List<CourseStop> forSchedule(UUID scheduleId) {
        return courseStops.of(scheduleId);
    }

    public Map<UUID, List<CourseStop>> forSchedules(Collection<UUID> scheduleIds) {
        return scheduleIds.isEmpty() ? Map.of() : courseStops.of(scheduleIds);
    }
}

package com.jaeychoi.omnime.domain.schedule.course;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 코스의 시험용 저장소. 차례는 실제 저장소와 같다 — 날 → 시각(없으면 뒤) → 적은 때 → id. */
public final class InMemoryCourseStops implements CourseStops {

    static final Comparator<CourseStop> ORDER = Comparator.comparing(CourseStop::day)
            .thenComparing(stop -> stop.time() == null ? 1 : 0)
            .thenComparing(CourseStop::time, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(CourseStop::createdAt)
            .thenComparing(CourseStop::id);

    private final Map<UUID, List<CourseStop>> bySchedule = new HashMap<>();

    @Override
    public List<CourseStop> of(UUID scheduleId) {
        return bySchedule.getOrDefault(scheduleId, List.of()).stream()
                .sorted(ORDER)
                .toList();
    }

    @Override
    public Map<UUID, List<CourseStop>> of(Collection<UUID> scheduleIds) {
        Map<UUID, List<CourseStop>> found = new LinkedHashMap<>();
        scheduleIds.forEach(id -> {
            List<CourseStop> stops = of(id);
            if (!stops.isEmpty()) {
                found.put(id, stops);
            }
        });
        return found;
    }

    @Override
    public int count(UUID scheduleId) {
        return bySchedule.getOrDefault(scheduleId, List.of()).size();
    }

    @Override
    public void add(UUID scheduleId, List<CourseStop> stops) {
        bySchedule.computeIfAbsent(scheduleId, key -> new ArrayList<>()).addAll(stops);
    }

    @Override
    public int replace(UUID scheduleId, CourseStop stop) {
        List<CourseStop> stops = bySchedule.getOrDefault(scheduleId, new ArrayList<>());
        for (int index = 0; index < stops.size(); index++) {
            if (stops.get(index).id().equals(stop.id())) {
                stops.set(index, stop);
                return 1;
            }
        }
        return 0;
    }

    @Override
    public int delete(UUID scheduleId, UUID stopId) {
        List<CourseStop> stops = bySchedule.getOrDefault(scheduleId, new ArrayList<>());
        return stops.removeIf(stop -> stop.id().equals(stopId)) ? 1 : 0;
    }

    @Override
    public void shiftDays(UUID scheduleId, long days) {
        List<CourseStop> stops = bySchedule.getOrDefault(scheduleId, new ArrayList<>());
        stops.replaceAll(stop -> new CourseStop(
                stop.id(),
                stop.day().plusDays(days),
                stop.time(),
                stop.title(),
                stop.location(),
                stop.memo(),
                stop.createdAt()));
    }
}

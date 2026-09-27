package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class JpaCourseStops implements CourseStops {

    private final CourseStopJpaRepository stops;
    private final TransactionTemplate transactionTemplate;

    @Override
    public List<CourseStop> of(UUID scheduleId) {
        return stops.findAllOf(scheduleId).stream()
                .map(CourseStopEntity::toDomain)
                .toList();
    }

    @Override
    public Map<UUID, List<CourseStop>> of(Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        return stops.findAllOf(scheduleIds).stream()
                .collect(Collectors.groupingBy(
                        CourseStopEntity::scheduleId,
                        LinkedHashMap::new,
                        Collectors.mapping(CourseStopEntity::toDomain, Collectors.toList())));
    }

    @Override
    public int count(UUID scheduleId) {
        return stops.countByScheduleId(scheduleId);
    }

    /** 여러 줄이 한 단위로 들어간다 — 다섯 줄 중 셋만 남는 일이 없게. */
    @Override
    public void add(UUID scheduleId, List<CourseStop> added) {
        transactionTemplate.executeWithoutResult(status -> stops.saveAll(added.stream()
                .map(stop -> CourseStopEntity.from(scheduleId, stop))
                .toList()));
    }

    @Override
    public int replace(UUID scheduleId, CourseStop stop) {
        Integer changed = transactionTemplate.execute(status -> stops.findByIdAndScheduleId(stop.id(), scheduleId)
                .map(entity -> {
                    entity.apply(stop);
                    return 1;
                })
                .orElse(0));
        return changed == null ? 0 : changed;
    }

    @Override
    public int delete(UUID scheduleId, UUID stopId) {
        return stops.deleteOne(scheduleId, stopId);
    }

    @Override
    public void shiftDays(UUID scheduleId, long days) {
        if (days != 0) {
            stops.shiftDays(scheduleId, days);
        }
    }

    /**
     * 일정 저장을 따라간다. 여정을 <b>통째로</b> 옮기면(첫 날과 마지막 날이 같은 날수만큼) 코스도 그만큼 옮긴다. 늘리거나 줄인
     * 것은 옮긴 것이 아니라 건드리지 않는다 — 기간 밖에 남은 줄은 앱이 "기간 밖 코스"로 모은다.
     *
     * <p>성격을 따지지 않는다. 여정이 아닌 일정에는 코스가 없거나, 여정에서 다른 성격으로 바꿔 감춰 둔 코스뿐이다. 감춘 코스도
     * 함께 옮겨야 다시 여정으로 돌렸을 때 제 날에 있다.
     */
    void follow(Schedule before, Schedule after) {
        long shifted = ItineraryDays.of(after).shiftedFrom(ItineraryDays.of(before));
        if (shifted != 0) {
            stops.shiftDays(after.id(), shifted);
        }
    }
}

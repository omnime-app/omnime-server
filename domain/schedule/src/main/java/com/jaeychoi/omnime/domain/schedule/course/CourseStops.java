package com.jaeychoi.omnime.domain.schedule.course;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 일정에 달린 코스. 날이 있어도 {@code schedules}가 아니라 자기 표에 산다({@link CourseStop}). */
public interface CourseStops {

    /** 차례대로(날 → 시각, 없으면 뒤 → 적은 때). */
    List<CourseStop> of(UUID scheduleId);

    /** 여러 일정의 코스를 한 번에. 목록 한 화면에 여정이 여럿이어도 한 번 묻는다. 코스가 없는 일정은 키가 없다. */
    Map<UUID, List<CourseStop>> of(Collection<UUID> scheduleIds);

    int count(UUID scheduleId);

    void add(UUID scheduleId, List<CourseStop> stops);

    /**
     * 한 줄을 통째로 바꾼다. <b>일정까지 조건에 넣는다</b> — 줄 id만으로 고치면 남의 코스를 번호만 알아내 건드릴 수 있다.
     *
     * @return 바꾼 행 수. 0이면 그 일정에 그런 줄이 없다
     */
    int replace(UUID scheduleId, CourseStop stop);

    /** @return 지운 행 수. 0이면 그 일정에 그런 줄이 없다 */
    int delete(UUID scheduleId, UUID stopId);

    /** 그 일정의 모든 코스를 {@code days}일 옮긴다. 여정을 통째로 옮길 때 같은 트랜잭션에서 부른다. */
    void shiftDays(UUID scheduleId, long days);
}

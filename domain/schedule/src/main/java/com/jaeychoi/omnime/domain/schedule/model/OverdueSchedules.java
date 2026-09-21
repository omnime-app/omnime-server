package com.jaeychoi.omnime.domain.schedule.model;

import java.util.List;

/**
 * 밀린 일 묶음.
 *
 * @param schedules 마감이 늦은 것부터. 화면은 이것을 맨 위 한 묶음으로 그린다
 * @param total 상한에 잘리기 전의 전체 수. "밀린 일 3"의 3이 이 값이다
 */
public record OverdueSchedules(List<Schedule> schedules, long total) {

    public static OverdueSchedules none() {
        return new OverdueSchedules(List.of(), 0);
    }
}

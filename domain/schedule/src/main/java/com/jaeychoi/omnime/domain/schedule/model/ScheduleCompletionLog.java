package com.jaeychoi.omnime.domain.schedule.model;

import java.time.LocalDate;
import java.util.List;

/**
 * 한 일정의 완료 기록.
 *
 * @param recentDates 최근 구간에 해낸 날들. 연속 일수와 점 그림을 앱이 이것으로 그린다
 * @param total 지금까지 해낸 전체 횟수. 끝난 챌린지의 성적("30회 중 24회")이 이 값을 쓴다
 */
public record ScheduleCompletionLog(List<LocalDate> recentDates, long total) {

    public static ScheduleCompletionLog empty() {
        return new ScheduleCompletionLog(List.of(), 0);
    }
}

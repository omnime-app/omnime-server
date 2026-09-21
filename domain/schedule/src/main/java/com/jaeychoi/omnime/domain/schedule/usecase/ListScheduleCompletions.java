package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleCompletionLog;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;

import lombok.RequiredArgsConstructor;

/**
 * 화면이 읽을 완료 기록을 꺼낸다.
 *
 * <p><b>연속 일수는 여기서 세지 않는다.</b> "며칠 연속"은 지금이 어느 날인가에 따라 달라지고, 그 지금은
 * 사용자 시간대의 것이다. 날짜 목록만 주면 앱이 센다 — 서버가 세면 시간대를 바꾸는 순간 값이 틀린다.
 */
@RequiredArgsConstructor
public class ListScheduleCompletions {

    /**
     * 상세가 받아 가는 기록의 길이. 연속 일수와 최근 점 그림이 읽는 구간이고, 그보다 오래된 회차는
     * 화면이 쓰지 않는다. 끊지 않으면 몇 년 된 매일 반복이 천 건짜리 응답이 된다 — 전체 성적은
     * {@link ScheduleCompletionLog#total()}이 숫자 하나로 대신한다.
     */
    static final int RECENT_DAYS = 400;

    private final ScheduleCompletions completions;

    /** 달력 한 화면분. 구간에 걸친 회차만 준다. */
    public Map<UUID, List<LocalDate>> inRange(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        return scheduleIds.isEmpty() ? Map.of() : completions.datesIn(scheduleIds, from, to);
    }

    /** 상세 한 건분. 최근 기록과 전체 횟수를 함께 준다. */
    public ScheduleCompletionLog forSchedule(UUID scheduleId, LocalDate today) {
        return new ScheduleCompletionLog(
                completions.datesSince(scheduleId, today.minusDays(RECENT_DAYS)), completions.countFor(scheduleId));
    }
}

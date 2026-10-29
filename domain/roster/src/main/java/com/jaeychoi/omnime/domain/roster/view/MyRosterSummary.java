package com.jaeychoi.omnime.domain.roster.view;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 내 근무 요약(화면 6절) — 게시된 revision으로 센다.
 *
 * @param cells 내 칸, 날짜 차례
 * @param workDays 근무한 날 수
 * @param workedMinutes 근무 시간 합계(휴게 제외)
 * @param weekendDays 토·일 근무 날 수
 * @param teamAverageWeekendDays 근무할 멤버 모두의 토·일 근무 날 수 평균
 * @param nightShifts 야간 근무 수
 */
public record MyRosterSummary(
        List<RosterAssignment> cells,
        int workDays,
        int workedMinutes,
        int weekendDays,
        double teamAverageWeekendDays,
        int nightShifts) {

    public MyRosterSummary {
        cells = List.copyOf(cells);
    }
}

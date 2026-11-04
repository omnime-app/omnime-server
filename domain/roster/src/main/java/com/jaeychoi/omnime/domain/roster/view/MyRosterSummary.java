package com.jaeychoi.omnime.domain.roster.view;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.check.UnmetRequest;

/**
 * 내 근무 요약(화면 6절) — 게시된 revision으로 센다.
 *
 * @param roster 게시된 근무표 — 근무 시간대·포지션 이름을 그 규칙으로 읽는다
 * @param cells 내 칸, 날짜 차례
 * @param workDays 근무한 날 수
 * @param workedMinutes 근무 시간 합계(휴게 제외)
 * @param weekendDays 토·일 근무 날 수
 * @param teamAverageWeekendDays 근무할 멤버 모두의 토·일 근무 날 수 평균
 * @param nightShifts 야간 근무 수
 * @param requestsMet 들어준 휴무 희망·원해요 수
 * @param requestsTotal 낸 휴무 희망·원해요 수. 신청하지 않았거나 직접 배정이면 0
 * @param unmet 들어주지 못한 신청과 그날의 사정
 */
public record MyRosterSummary(
        Roster roster,
        List<RosterAssignment> cells,
        int workDays,
        int workedMinutes,
        int weekendDays,
        double teamAverageWeekendDays,
        int nightShifts,
        int requestsMet,
        int requestsTotal,
        List<UnmetRequest> unmet,
        MemberAccounts accounts) {

    public MyRosterSummary {
        cells = List.copyOf(cells);
        unmet = List.copyOf(unmet);
    }

    /** 신청 반영을 붙인 요약. */
    public MyRosterSummary withRequests(int met, int total, List<UnmetRequest> notMet) {
        return new MyRosterSummary(
                roster,
                cells,
                workDays,
                workedMinutes,
                weekendDays,
                teamAverageWeekendDays,
                nightShifts,
                met,
                total,
                notMet,
                accounts);
    }
}

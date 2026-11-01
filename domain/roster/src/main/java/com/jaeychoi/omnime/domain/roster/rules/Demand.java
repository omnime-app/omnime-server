package com.jaeychoi.omnime.domain.roster.rules;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 시간대 × 포지션 한 칸의 필요 인원. 표에 없는 칸은 0명이다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record Demand(String shiftId, String positionId, int weekday, int weekend) {

    /**
     * 칸 하나의 상한 — 특정 날 인원({@code DayDemand.MAX_COUNT})과 같은 하나의 값이다(재설계 5-1, 앱 화면과 같은 0~99). DB의
     * {@code roster_base_demands}·{@code roster_day_demands} 검사도 같은 값이다.
     */
    public static final int MAX_COUNT = 99;

    public Demand {
        if (weekday < 0 || weekday > MAX_COUNT || weekend < 0 || weekend > MAX_COUNT) {
            throw new InvalidRuleBookException(
                    Reason.INVALID_COUNT, "demand counts must be between 0 and " + MAX_COUNT);
        }
    }
}

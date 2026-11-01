package com.jaeychoi.omnime.domain.roster.rules;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 시간대 × 포지션 한 칸의 필요 인원. 표에 없는 칸은 0명이다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record Demand(String shiftId, String positionId, int weekday, int weekend) {

    /** 화면이 칸마다 0~9를 고른다(앱 RosterDemand.maxCount). 특정 날 인원(DayDemand, 0~99)과는 다른 값이다. DB 검사도 같다. */
    public static final int MAX_COUNT = 9;

    public Demand {
        if (weekday < 0 || weekday > MAX_COUNT || weekend < 0 || weekend > MAX_COUNT) {
            throw new InvalidRuleBookException(
                    Reason.INVALID_COUNT, "demand counts must be between 0 and " + MAX_COUNT);
        }
    }
}

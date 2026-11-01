package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;

import com.jaeychoi.omnime.domain.roster.rules.Demand;

/**
 * 특정 날 인원 — 그날 그 근무·포지션만 근무 규칙과 다르게. 0이면 그날 그 칸은 근무가 없다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record DayDemand(LocalDate date, String shiftId, String positionId, int count) {

    /** 필요 인원과 같은 상한 하나({@link Demand#MAX_COUNT}). */
    public static final int MAX_COUNT = Demand.MAX_COUNT;
}

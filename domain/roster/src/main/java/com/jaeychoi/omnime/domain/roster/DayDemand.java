package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;

/**
 * 특정 날 인원 — 그날 그 근무·포지션만 근무 규칙과 다르게. 0이면 그날 그 칸은 근무가 없다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record DayDemand(LocalDate date, String shiftId, String positionId, int count) {

    public static final int MAX_COUNT = 99;
}

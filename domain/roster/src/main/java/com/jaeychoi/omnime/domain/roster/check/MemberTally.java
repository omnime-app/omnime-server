package com.jaeychoi.omnime.domain.roster.check;

import java.util.UUID;

/**
 * 한 사람의 이번 근무표 합계 — 근무 수, 근무한 날, 근무 시간(휴게 뺀 분), 주말·야간·공휴일 근무 수. "되도록" 조건(고르게)은 경고가
 * 아니라 이 숫자로 보인다.
 */
public record MemberTally(
        UUID userId, int shifts, int days, int workedMinutes, int weekendShifts, int nightShifts, int holidayShifts) {}

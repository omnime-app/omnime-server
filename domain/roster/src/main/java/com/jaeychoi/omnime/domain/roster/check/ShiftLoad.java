package com.jaeychoi.omnime.domain.roster.check;

/**
 * 한 사람이 바꾼 뒤 그날 근무가 어떻게 되는지 — 받는 쪽 시트의 "맡으면 12월 근무 18일 · 연속 3일째 · 주 5일째"(화면 2-1 ③).
 *
 * @param workDays 이 근무표에서 근무하는 날 수
 * @param consecutiveDays 그날이 든 연속 근무 일수(같은 모임의 게시된 앞뒤 근무표까지 잇는다). 그날 쉬면 0
 * @param weekDays 그날이 든 주(월~일)에 근무하는 날 수(앞뒤 근무표 포함)
 */
public record ShiftLoad(int workDays, int consecutiveDays, int weekDays) {}

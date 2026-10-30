package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 대안의 숫자(화면 4절).
 *
 * @param requestsMetPercent 신청 반영 % — 휴무 희망·원해요·원하는 근무 수를 얼마나 들어줬나. 낸 신청이 없으면 100
 * @param countSpread 근무 수 차이(가장 많은 사람 − 가장 적은 사람)
 * @param weekendSpread 주말 근무 차이
 * @param maxConsecutive 가장 긴 연속 근무 일수
 * @param violations 다듬기 경고가 될 수(부족한 칸 + 반드시 조건의 어김). 찾은 대안이면 0이다
 */
public record CandidateScores(
        int requestsMetPercent, int countSpread, int weekendSpread, int maxConsecutive, int violations) {}

package com.jaeychoi.omnime.domain.roster.check;

import java.util.List;
import java.util.UUID;

/**
 * 한 사람의 이번 근무표 합계 — 근무 수, 근무한 날, 근무 시간(휴게 뺀 분), 주말·야간·공휴일 근무 수, 신청 반영. "되도록" 조건(고르게)과
 * 휴무 희망·원해요는 경고가 아니라 이 숫자로 보인다.
 *
 * @param requestsMet 들어준 휴무 희망·원해요 수
 * @param requestsTotal 낸 휴무 희망·원해요 수("신청 반영 5개 중 4개"). 신청하지 않았으면 0
 * @param unmet 들어주지 못한 신청, 날짜 차례
 */
public record MemberTally(
        UUID memberId,
        int shifts,
        int days,
        int workedMinutes,
        int weekendShifts,
        int nightShifts,
        int holidayShifts,
        int requestsMet,
        int requestsTotal,
        List<UnmetRequest> unmet) {

    public MemberTally {
        unmet = List.copyOf(unmet);
    }
}

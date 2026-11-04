package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;

/**
 * 칸 하나(날 × 근무 × 포지션)의 바꿔 줄 사람 — 부족 경고 시트·칸 꾹 누르기. 이미 그 근무에 든 사람은 빠진다.
 *
 * @param accounts 후보(근무 멤버 번호)를 응답에 회원 번호로 싣는 짝
 */
public record CellCandidates(
        LocalDate date,
        String shiftId,
        String positionId,
        int required,
        int assigned,
        List<Candidate> candidates,
        MemberAccounts accounts) {

    public CellCandidates {
        candidates = List.copyOf(candidates);
    }
}

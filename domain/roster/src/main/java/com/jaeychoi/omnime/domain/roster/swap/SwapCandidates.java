package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 내 근무 하나를 바꿀 후보(화면 2절 "바꿀 수 있는 근무"·2-1 ① "그날 쉬는 사람"). 고를 수 있는 것 먼저 — 근무 수가 적은 사람부터 — 그다음 고를 수
 * 없는 것.
 *
 * @param roster 근무 시간대·포지션 이름을 읽을 근무표
 * @param from 내 근무 — 게시된 칸
 * @param deadline 이 근무를 바꿀 수 있는 때 — 근무 시작 − 바꿀 수 있는 때(맞교환은 상대 칸의 마감도 따로 본다)
 * @param accounts 칸·어김의 사람(근무 멤버 번호)을 응답에 회원 번호로 싣는 짝
 * @param ownerAlertedAt 대신할 사람 찾기에 물을 사람이 없어 이 근무로 모임장에게 알린 때("알렸어요"). 대신할 사람 찾기가 아니거나 알리지
 *     않았으면 비어 있다
 */
public record SwapCandidates(
        Roster roster,
        SwapKind kind,
        RosterAssignment from,
        Instant deadline,
        List<SwapCandidate> candidates,
        Instant ownerAlertedAt,
        MemberAccounts accounts) {

    public SwapCandidates {
        candidates = List.copyOf(candidates);
    }
}

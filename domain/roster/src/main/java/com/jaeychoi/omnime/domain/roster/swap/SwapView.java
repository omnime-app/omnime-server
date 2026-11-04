package com.jaeychoi.omnime.domain.roster.swap;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.ShiftLoad;

/**
 * 근무 바꾸기 요청 하나를 보는 자리 — 받는 쪽 시트·모임장 승인 시트(화면 2-1 ③·3·4절). 근무 시간대·포지션 이름은 그 근무표의 규칙으로 읽는다.
 *
 * @param viewerIsOwner 보는 사람이 모임장이다 — 모임장은 차단 관계여도 이름을 본다(공과 사)
 * @param check 열린 요청을 지금 게시본으로 다시 센 것. 닫혔거나 게시본과 더는 맞지 않으면(다음 쓰기가 STALE로 닫는다) 비어 있다. 아직
 *     아무도 맡지 않은 대신할 사람 찾기는 물은 사람에게만 — 그 사람이 맡는다고 센 것
 * @param invitees 대신할 사람 찾기의 물은 사람과 답 — 요청한 사람·모임장에게는 모두, 물은 사람(맡은 사람 포함)에게는 자기 한 줄. 다른 종류는 비어
 *     있다
 */
public record SwapView(RosterSwap swap, Roster roster, boolean viewerIsOwner, Check check, List<SwapInvitee> invitees) {

    public SwapView {
        invitees = List.copyOf(invitees);
    }

    /**
     * 바꾼 뒤 모양.
     *
     * @param violations 바꾸면 새로 생기는 반드시 지킬 조건의 어김 — 비면 "조건 모두 지켜요"
     * @param requester 요청한 사람의 바꾼 뒤 근무 — 맞교환이면 받을 칸의 날, 넘기기면 내놓는 날(그날 쉰다)
     * @param target 상대의 바꾼 뒤 근무 — 받을 칸의 날
     */
    public record Check(
            List<ConditionViolation> violations, ShiftLoad requester, ShiftLoad target, MemberAccounts accounts) {

        public Check {
            violations = List.copyOf(violations);
        }
    }
}

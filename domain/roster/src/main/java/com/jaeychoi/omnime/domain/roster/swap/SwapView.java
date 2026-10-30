package com.jaeychoi.omnime.domain.roster.swap;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.ShiftLoad;

/**
 * 근무 바꾸기 요청 하나를 보는 자리 — 받는 쪽 시트·모임장 승인 시트(화면 2-1 ③·3·4절). 근무 시간대·포지션 이름은 그 근무표의 규칙으로 읽는다.
 *
 * @param viewerIsOwner 보는 사람이 모임장이다 — 모임장은 차단 관계여도 이름을 본다(공과 사)
 * @param check 열린 요청을 지금 게시본으로 다시 센 것. 닫혔거나 게시본과 더는 맞지 않으면(다음 쓰기가 STALE로 닫는다) 비어 있다
 */
public record SwapView(RosterSwap swap, Roster roster, boolean viewerIsOwner, Check check) {

    /**
     * 바꾼 뒤 모양.
     *
     * @param violations 바꾸면 새로 생기는 반드시 지킬 조건의 어김 — 비면 "조건 모두 지켜요"
     * @param requester 요청한 사람의 바꾼 뒤 근무 — 맞교환이면 받을 칸의 날, 넘기기면 내놓는 날(그날 쉰다)
     * @param target 상대의 바꾼 뒤 근무 — 받을 칸의 날
     */
    public record Check(List<ConditionViolation> violations, ShiftLoad requester, ShiftLoad target) {

        public Check {
            violations = List.copyOf(violations);
        }
    }
}

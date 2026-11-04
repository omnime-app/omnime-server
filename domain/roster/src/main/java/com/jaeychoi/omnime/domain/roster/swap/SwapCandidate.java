package com.jaeychoi.omnime.domain.roster.swap;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.ShiftLoad;

/**
 * 근무 바꾸기 후보 하나(화면 2절·2-1 ①) — 고를 수 있거나, 까닭과 함께 "어김"(회색, 고를 수 없음). 차단 관계인 사람은 후보에 아예 없다.
 *
 * @param userId 후보의 회원 번호
 * @param to 맞교환이면 상대의 칸. 넘기기·대신할 사람 찾기는 비어 있다(그날 쉬는 사람이다)
 * @param reason 고를 수 없으면 그 까닭. 고를 수 있으면 비어 있다
 * @param violations 바꾸면 새로 생기는 반드시 지킬 조건의 어김(사람·조건·숫자) — 까닭이 {@link Reason#BREAKS_CONDITIONS}일 때만
 * @param load 바꾼 뒤 이 사람의 그날 근무 — "맡으면 12월 근무 18일 · 연속 3일째"
 */
public record SwapCandidate(
        UUID userId, RosterAssignment to, Reason reason, List<ConditionViolation> violations, ShiftLoad load) {

    public enum Reason {
        /** 받을 칸의 포지션을 할 수 없다("바리스타 아님"). 맞교환이면 두 사람 중 하나라도. */
        POSITION_NOT_ALLOWED,
        /** 받을 날에 "안 돼요"를 냈다("그날 안 돼요"). 맞교환이면 두 사람 중 하나라도. */
        UNAVAILABLE,
        /** 바꾸면 반드시 지킬 조건을 어긴다("맡으면 휴식 8시간"). */
        BREAKS_CONDITIONS,
        /** 상대의 그 근무에 열린 근무 바꾸기가 이미 있다. */
        SHIFT_BUSY
    }

    public SwapCandidate {
        violations = List.copyOf(violations);
    }

    public boolean selectable() {
        return reason == null;
    }
}

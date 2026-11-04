package com.jaeychoi.omnime.domain.roster.check;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;

/**
 * 다듬기 경고 — 부족한 칸과 반드시 지킬 조건의 어김, 그리고 사람마다 합계. 허용된 어김도 함께 나간다({@code waived}).
 *
 * <p>"되도록"은 경고하지 않는다(화면 5절) — 합계 숫자로만 보인다.
 *
 * @param accounts 어김·합계의 사람(근무 멤버 번호)을 응답에 회원 번호로 싣는 짝
 */
public record RosterCheck(
        List<Shortage> shortages,
        List<ConditionViolation> violations,
        List<MemberTally> tallies,
        MemberAccounts accounts) {

    public RosterCheck {
        shortages = List.copyOf(shortages);
        violations = List.copyOf(violations);
        tallies = List.copyOf(tallies);
    }

    /** 게시 확인 창의 "규칙을 어긴 칸이 N개" — 허용되지 않은 경고 수. */
    public int openWarnings() {
        return shortages.size()
                + (int) violations.stream()
                        .filter(violation -> !violation.waived())
                        .count();
    }
}

package com.jaeychoi.omnime.domain.roster.swap;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 바꾼 뒤 모양이 반드시 지킬 조건을 어긴다(409, Q3). 멤버의 요청·수락은 막고, 모임장의 승인은 {@code forced: true}를 함께 보낼 때만 된다. 새로
 * 생기는 어김을 함께 준다(사람·조건·숫자).
 */
public class RosterSwapBreaksConditionsException extends DomainException {

    private final List<ConditionViolation> violations;
    private final MemberAccounts accounts;

    /** @param accounts 어김의 사람(근무 멤버 번호)을 응답에 회원 번호로 싣는 짝 */
    public RosterSwapBreaksConditionsException(List<ConditionViolation> violations, MemberAccounts accounts) {
        super("the swap breaks " + violations.size() + " hard conditions");
        this.violations = List.copyOf(violations);
        this.accounts = accounts;
    }

    public List<ConditionViolation> violations() {
        return violations;
    }

    public MemberAccounts accounts() {
        return accounts;
    }
}

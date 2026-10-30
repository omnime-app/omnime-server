package com.jaeychoi.omnime.domain.roster.swap;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 바꾼 뒤 모양이 반드시 지킬 조건을 어긴다(409, Q3). 멤버의 요청·수락은 막고, 모임장의 승인은 {@code forced: true}를 함께 보낼 때만 된다. 새로
 * 생기는 어김을 함께 준다(사람·조건·숫자).
 */
public class RosterSwapBreaksConditionsException extends DomainException {

    private final List<ConditionViolation> violations;

    public RosterSwapBreaksConditionsException(List<ConditionViolation> violations) {
        super("the swap breaks " + violations.size() + " hard conditions");
        this.violations = List.copyOf(violations);
    }

    public List<ConditionViolation> violations() {
        return violations;
    }
}

package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 말로 바꾼 칸이 반드시 지킬 조건을 어기는데 "조건 무시하고 바꾸기"로 확인받지 않았다(409). 카드를 만들 때는 어기지 않았는데 그사이 근무표가 바뀐
 * 경우다. 새로 생기는 어김을 함께 준다.
 */
public class RosterEditBreaksConditionsException extends DomainException {

    private final List<ConditionViolation> violations;

    public RosterEditBreaksConditionsException(List<ConditionViolation> violations) {
        super("the cell edit breaks " + violations.size() + " hard conditions");
        this.violations = List.copyOf(violations);
    }

    public List<ConditionViolation> violations() {
        return violations;
    }
}

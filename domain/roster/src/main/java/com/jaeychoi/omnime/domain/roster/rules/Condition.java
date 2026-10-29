package com.jaeychoi.omnime.domain.roster.rules;

import com.jaeychoi.omnime.domain.roster.rules.ConditionType.Hardness;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 조건 하나. 목록에 없으면 꺼진 것이다.
 *
 * @param value 조건의 숫자(일·시간). 값이 없는 조건이면 비어 있다
 * @param hard 반드시(어기면 경고) / 되도록(점수로만)
 */
public record Condition(ConditionType type, Integer value, boolean hard) {

    public Condition {
        if (type == null) {
            throw new InvalidRuleBookException(Reason.UNKNOWN_CONDITION, "condition type is missing");
        }
        value = type.accepted(value).orElse(null);
        if ((type.hardness() == Hardness.HARD_ONLY && !hard) || (type.hardness() == Hardness.SOFT_ONLY && hard)) {
            throw new InvalidRuleBookException(
                    Reason.CONDITION_HARDNESS_NOT_ALLOWED, type + " cannot be " + (hard ? "hard" : "soft"));
        }
    }
}

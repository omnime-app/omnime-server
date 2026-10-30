package com.jaeychoi.omnime.domain.roster.request;

import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

/**
 * 한 사람이 한 근무표에 낼 수 있는 신청 수(근무 규칙 › 근무 조건 › 신청).
 *
 * <ul>
 *   <li>휴무 희망 — 조건 "휴무 희망 최대"의 값. 조건이 꺼져 있으면 기간의 날 수(막지 않는다).
 *   <li>안 돼요 — 조건 "안 돼요 최대"의 값. 값이 비었거나 조건이 꺼져 있으면 기간의 절반(Q5) — 한 사람이 다 "안 돼요"로 칠하면 근무표가
 *       나오지 않는다.
 * </ul>
 */
public record RequestLimits(int maxOffWishes, int maxUnavailable) {

    public static RequestLimits of(RuleBook rules, int periodDays) {
        int offWishes = rules.condition(ConditionType.MAX_OFF_WISHES)
                .map(Condition::value)
                .orElse(periodDays);
        int unavailable = rules.condition(ConditionType.MAX_UNAVAILABLE)
                .map(Condition::value)
                .orElse(periodDays / 2);
        return new RequestLimits(offWishes, unavailable);
    }
}

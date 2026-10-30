package com.jaeychoi.omnime.domain.roster.rules;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 짝 하나 — 두 사람과 선택 기간. 함께 근무는 <b>방향이 있다</b>: "하은이 근무하는 날 서연도 반드시"처럼 {@code first}가 근무하면
 * {@code second}가 같은 날 같은 근무에 있어야 하고, 그 반대는 묻지 않는다(교육하는 사람은 혼자 근무할 수 있다). 따로 근무는 방향이
 * 없다.
 *
 * @param from 이날부터만 건다. 비면 처음부터
 * @param to 이날까지만 건다. 비면 끝까지
 */
public record Pair(PairKind kind, UUID first, UUID second, LocalDate from, LocalDate to, boolean hard) {

    public Pair {
        if (kind == null || first == null || second == null || first.equals(second)) {
            throw new InvalidRuleBookException(Reason.INVALID_PAIR, "a pair needs a kind and two different members");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRuleBookException(Reason.INVALID_PAIR, "pair range ends before it starts");
        }
    }

    public boolean covers(LocalDate date) {
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }

    public boolean involves(UUID userId) {
        return first.equals(userId) || second.equals(userId);
    }
}

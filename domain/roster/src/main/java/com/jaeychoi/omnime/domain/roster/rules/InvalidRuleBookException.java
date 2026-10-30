package com.jaeychoi.omnime.domain.roster.rules;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 규칙(틀·근무표의 규칙 덩어리)이 형 검사를 통과하지 못했다(400). 화면이 칸마다 알리도록 까닭을 {@link Reason}으로 가른다. */
public class InvalidRuleBookException extends DomainException {

    public enum Reason {
        UNSUPPORTED_VERSION,
        NO_SHIFTS,
        TOO_MANY_SHIFTS,
        TOO_MANY_POSITIONS,
        INVALID_ID,
        DUPLICATE_ID,
        INVALID_NAME,
        DUPLICATE_CODE,
        INVALID_TIME,
        INVALID_BREAK,
        UNKNOWN_SHIFT,
        UNKNOWN_POSITION,
        POSITION_REQUIRED,
        DUPLICATE_DEMAND,
        INVALID_COUNT,
        UNKNOWN_CONDITION,
        DUPLICATE_CONDITION,
        CONDITION_VALUE_OUT_OF_RANGE,
        CONDITION_HARDNESS_NOT_ALLOWED,
        INVALID_PAIR,
        TOO_MANY_PAIRS,
        /** 근무 바꾸기의 "근무 시작 몇 시간 전까지"가 0~168시간 밖이다. */
        SWAP_LOCK_HOURS_OUT_OF_RANGE
    }

    private final Reason reason;

    public InvalidRuleBookException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

package com.jaeychoi.omnime.domain.category.shift;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 시간대 하나가 규칙을 어겼다 — 400 {@code SHIFT_TYPE_INVALID}, 까닭은 {@code details[0].reason}. */
public class InvalidShiftTypeException extends DomainException {

    public enum Reason {
        /** 이름이 비었거나 20자를 넘는다. */
        INVALID_NAME,
        /** 약칭이 비었거나 3자를 넘는다. */
        INVALID_CODE,
        /** 시작·끝이 없거나 같다. */
        INVALID_TIME,
        /** 휴게가 음수이거나 근무 길이보다 길다. */
        INVALID_BREAK,
        /** 색이 비었거나 16자를 넘는다. */
        INVALID_COLOR,
        /** 한 종류 안에 같은 약칭이 둘이다. */
        DUPLICATE_CODE
    }

    private final Reason reason;

    public InvalidShiftTypeException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

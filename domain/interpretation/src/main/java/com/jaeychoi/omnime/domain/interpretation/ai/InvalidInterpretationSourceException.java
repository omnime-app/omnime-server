package com.jaeychoi.omnime.domain.interpretation.ai;

import com.jaeychoi.omnime.support.common.DomainException;

/** 해석 입력의 출처는 정규화하고 나서도 비어 있으면 안 된다. */
public class InvalidInterpretationSourceException extends DomainException {

    public InvalidInterpretationSourceException(String value) {
        super("Interpretation source must not be blank: " + (value == null ? "null" : "\"" + value + "\""));
    }
}

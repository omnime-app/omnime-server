package com.jaeychoi.omnime.domain.user.automation;

import com.jaeychoi.omnime.support.common.DomainException;

/** 자동 처리 최소 신뢰도는 0.0에서 1.0 사이여야 한다. */
public class InvalidMinimumConfidenceException extends DomainException {

    public InvalidMinimumConfidenceException(double minimumConfidence) {
        super("Minimum confidence must be between 0.0 and 1.0: " + minimumConfidence);
    }
}

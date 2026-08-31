package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 실패하지 않았거나 사용자가 직접 보낸 것이 아닌 요청을 다시 보내려 한 경우다. */
public class InterpretationJobNotRetryableException extends DomainException {

    public InterpretationJobNotRetryableException(UUID jobId, InterpretationJobStatus status) {
        super("Interpretation job " + jobId + " is not retryable in status " + status);
    }
}

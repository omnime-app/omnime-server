package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 아직 끝나지 않은 요청을 다시 보내려 한 경우다. 결과가 없는데 다시 보낼 이유가 없다. */
public class InterpretationJobNotRetryableException extends DomainException {

    public InterpretationJobNotRetryableException(UUID jobId, InterpretationJobStatus status) {
        super("Interpretation job " + jobId + " is not retryable in status " + status);
    }
}

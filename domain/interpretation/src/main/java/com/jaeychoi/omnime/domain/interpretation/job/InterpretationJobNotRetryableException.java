package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 아직 끝나지 않은 요청을 다시 보내려 한 경우다. 결과가 없는데 다시 보낼 이유가 없다. */
public class InterpretationJobNotRetryableException extends DomainException {

    public InterpretationJobNotRetryableException(UUID jobId, InterpretationJobStatus status) {
        super("Interpretation job " + jobId + " is not retryable in status " + status);
    }

    /**
     * 같은 원본에 재시도가 이미 있는 경우다. <b>미리 보는 검사가 아니라 부분 유니크 인덱스가 잡은
     * 것</b>이라 동시에 온 요청 중 진 쪽이 여기로 온다. 원인을 보존해 올린다.
     */
    public InterpretationJobNotRetryableException(UUID originalJobId, Throwable cause) {
        super("Interpretation job " + originalJobId + " has already been retried", cause);
    }
}

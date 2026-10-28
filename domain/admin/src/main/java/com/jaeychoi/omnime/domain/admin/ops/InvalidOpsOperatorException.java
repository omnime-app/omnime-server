package com.jaeychoi.omnime.domain.admin.ops;

import com.jaeychoi.omnime.support.common.DomainException;

/** 짝을 맺을 수 없다 — 운영 채널 사용자 id의 모양이 틀렸거나, 활성 OPERATOR·OWNER가 아닌 관리자다. HTTP 400. */
public class InvalidOpsOperatorException extends DomainException {

    public enum Reason {
        /** 17~20자리 숫자가 아니다. */
        CHANNEL_USER_REF,
        /** 정지됐거나 VIEWER다. */
        NOT_ELIGIBLE
    }

    private final Reason reason;

    public InvalidOpsOperatorException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

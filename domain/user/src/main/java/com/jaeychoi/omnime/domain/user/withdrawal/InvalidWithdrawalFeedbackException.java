package com.jaeychoi.omnime.domain.user.withdrawal;

import com.jaeychoi.omnime.support.common.DomainException;

/** 탈퇴 사유가 규칙을 벗어났다(사유가 없거나 글이 너무 길다). HTTP 400으로 매핑된다. */
public class InvalidWithdrawalFeedbackException extends DomainException {

    public InvalidWithdrawalFeedbackException(String message) {
        super(message);
    }
}

package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 탈퇴 사유가 없다. HTTP 404로 매핑된다. */
public class WithdrawalFeedbackNotFoundException extends DomainException {

    public WithdrawalFeedbackNotFoundException(UUID id) {
        super("withdrawal feedback not found: " + id);
    }
}

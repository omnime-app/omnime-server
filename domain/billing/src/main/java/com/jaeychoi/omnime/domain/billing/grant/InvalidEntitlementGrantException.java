package com.jaeychoi.omnime.domain.billing.grant;

import com.jaeychoi.omnime.support.common.DomainException;

/** 줄 수 없는 권한. 끝나는 때가 지났거나 너무 멀거나, 이유가 없다. 값을 고치면 통과한다. */
public class InvalidEntitlementGrantException extends DomainException {

    public InvalidEntitlementGrantException(String message) {
        super(message);
    }
}

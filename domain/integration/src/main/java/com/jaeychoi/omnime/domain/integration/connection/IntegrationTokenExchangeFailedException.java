package com.jaeychoi.omnime.domain.integration.connection;

import com.jaeychoi.omnime.support.common.DomainException;

/** 토큰 교환이 실패했다. 사용자가 다시 시도하면 될 수도 있는 실패다. */
public class IntegrationTokenExchangeFailedException extends DomainException {

    public IntegrationTokenExchangeFailedException(String message) {
        super(message);
    }

    public IntegrationTokenExchangeFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}

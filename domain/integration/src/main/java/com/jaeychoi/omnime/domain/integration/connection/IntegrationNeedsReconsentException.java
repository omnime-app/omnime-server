package com.jaeychoi.omnime.domain.integration.connection;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 갱신이 끝내 실패해 이 연동은 사용자가 다시 연결해야 한다. */
public class IntegrationNeedsReconsentException extends DomainException {

    public IntegrationNeedsReconsentException(UUID connectionId) {
        super("Integration connection needs to be reconnected: " + connectionId);
    }
}

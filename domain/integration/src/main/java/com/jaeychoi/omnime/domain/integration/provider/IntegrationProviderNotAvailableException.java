package com.jaeychoi.omnime.domain.integration.provider;

import com.jaeychoi.omnime.support.common.DomainException;

/** 카탈로그에는 있지만 아직 연결할 수 없는 provider다. 준비되면 카탈로그 행만 바꾸면 된다. */
public class IntegrationProviderNotAvailableException extends DomainException {

    public IntegrationProviderNotAvailableException(String key) {
        super("Integration provider is not available yet: " + key);
    }
}

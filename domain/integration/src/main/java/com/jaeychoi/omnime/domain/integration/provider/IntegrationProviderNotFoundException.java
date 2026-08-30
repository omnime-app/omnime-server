package com.jaeychoi.omnime.domain.integration.provider;

import com.jaeychoi.omnime.support.common.DomainException;

/** 카탈로그에 없는 provider key다. */
public class IntegrationProviderNotFoundException extends DomainException {

    public IntegrationProviderNotFoundException(String key) {
        super("Integration provider not found: " + key);
    }
}

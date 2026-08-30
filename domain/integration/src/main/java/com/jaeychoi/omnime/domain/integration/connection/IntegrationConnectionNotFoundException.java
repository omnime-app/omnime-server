package com.jaeychoi.omnime.domain.integration.connection;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다른 사용자의 연동에 접근한 경우도 여기로 온다. 존재 여부를 알려 주지 않는다. */
public class IntegrationConnectionNotFoundException extends DomainException {

    public IntegrationConnectionNotFoundException(UUID id) {
        super("Integration connection not found: " + id);
    }
}

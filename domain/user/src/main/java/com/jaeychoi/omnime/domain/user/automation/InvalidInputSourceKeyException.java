package com.jaeychoi.omnime.domain.user.automation;

import com.jaeychoi.omnime.support.common.DomainException;

/** 입력 출처 키는 정규화하고 나서도 비어 있으면 안 된다. */
public class InvalidInputSourceKeyException extends DomainException {

    public InvalidInputSourceKeyException(String key) {
        super("Input source key must not be blank: " + (key == null ? "null" : "\"" + key + "\""));
    }
}

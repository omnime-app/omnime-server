package com.jaeychoi.omnime.app.api.config;

import com.jaeychoi.omnime.support.common.DomainException;

/** 실재하지 않는 입력 출처 키다. 연동 카탈로그에도 없고 직접 입력 종류도 아니다. */
public class UnknownInputSourceKeyException extends DomainException {

    public UnknownInputSourceKeyException(String key) {
        super("Unknown input source key: " + key);
    }
}

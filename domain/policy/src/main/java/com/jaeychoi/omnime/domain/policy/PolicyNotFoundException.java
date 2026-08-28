package com.jaeychoi.omnime.domain.policy;

import com.jaeychoi.omnime.support.common.DomainException;

/** 알 수 없는 정책 유형이거나, 유형은 유효하지만 현재 시행 중인 버전이 없는 경우다. */
public class PolicyNotFoundException extends DomainException {

    public PolicyNotFoundException(String message) {
        super(message);
    }
}

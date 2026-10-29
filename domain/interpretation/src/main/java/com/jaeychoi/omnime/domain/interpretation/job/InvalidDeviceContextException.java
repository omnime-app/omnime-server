package com.jaeychoi.omnime.domain.interpretation.job;

import com.jaeychoi.omnime.support.common.DomainException;

/** 보낸 말의 기기 문맥이 앱이 고를 수 있는 값 밖이다 — 글자 크기 단계가 넘치거나 주 시작이 화요일이다. 앱이 고칠 일이라 400이다. */
public class InvalidDeviceContextException extends DomainException {

    public InvalidDeviceContextException(String message) {
        super(message);
    }
}

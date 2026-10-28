package com.jaeychoi.omnime.domain.support.ops;

import com.jaeychoi.omnime.support.common.DomainException;

/** 운영 채널의 서명이 서지 않았다. 사유는 바깥에 알리지 않는다. */
public class OpsSignatureException extends DomainException {

    public OpsSignatureException(String message) {
        super(message);
    }
}

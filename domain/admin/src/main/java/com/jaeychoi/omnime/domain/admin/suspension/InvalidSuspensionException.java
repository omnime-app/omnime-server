package com.jaeychoi.omnime.domain.admin.suspension;

import com.jaeychoi.omnime.support.common.DomainException;

/** 정지 요청이 규칙에 맞지 않는다 — 까닭이 비었거나 길거나, 풀리는 때가 지금보다 앞이다. HTTP 400. */
public class InvalidSuspensionException extends DomainException {

    public InvalidSuspensionException(String message) {
        super(message);
    }
}

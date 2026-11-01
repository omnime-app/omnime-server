package com.jaeychoi.omnime.domain.admin.catalog;

import com.jaeychoi.omnime.support.common.DomainException;

/** 나눠 볼 수 없는 속성이다 — 카탈로그에 없거나 {@code int}다. HTTP 400으로 매핑된다. */
public class InvalidBreakdownException extends DomainException {

    public InvalidBreakdownException(String message) {
        super(message);
    }
}

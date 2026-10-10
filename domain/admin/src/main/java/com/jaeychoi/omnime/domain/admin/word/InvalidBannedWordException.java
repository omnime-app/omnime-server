package com.jaeychoi.omnime.domain.admin.word;

import com.jaeychoi.omnime.support.common.DomainException;

/** 넣으려는 금칙어가 규칙에 맞지 않는다 — 비었거나, 너무 길거나, 너무 많거나, 모르는 갈래다. HTTP 400. */
public class InvalidBannedWordException extends DomainException {

    public InvalidBannedWordException(String message) {
        super(message);
    }
}
